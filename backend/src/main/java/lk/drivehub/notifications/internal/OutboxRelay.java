package lk.drivehub.notifications.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.annotation.PreDestroy;

import lk.drivehub.shared.persistence.UuidBytes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

/**
 * Transactional-outbox relay: publishes queued {@code notification_outbox} rows to RabbitMQ, where
 * notification-service picks them up and delivers them (docs/phase3-design.md). Active with
 * {@code drivehub.notifications.delivery=broker}; replaces {@link OutboxDispatcher}.
 * <p>
 * Guarantees, step by step:
 * <ol>
 * <li>Rows are claimed with {@code FOR UPDATE SKIP LOCKED}: several backend pods never relay the same row at once.</li>
 * <li>Each message waits for a <b>publisher confirm</b> (correlated): the row is marked only once RabbitMQ has stored it.</li>
 * <li>It is published <b>mandatory</b>: if no queue is bound (notification-service never started), the broker
 * returns it instead of dropping it, and the row stays {@code queued}.</li>
 * <li>If the process dies after publishing but before committing, the row is published again later
 * (<b>at-least-once</b>). The consumer ignores the duplicate by {@code messageId}.</li>
 * <li>A broker outage never fails a message: the row keeps its attempt count, gets {@code last_error},
 * and the next poll tries again. Meanwhile the API keeps serving (RabbitMQ isn't in the readiness check).</li>
 * </ol>
 * In this mode {@code status = 'sent'} means <i>handed over to notification-service</i>; the delivery
 * result lives in notification-service's own database.
 */
@Component
@ConditionalOnProperty(name = "drivehub.notifications.delivery", havingValue = "broker")
class OutboxRelay implements OutboxWorker {

	static final String EXCHANGE = "drivehub.notifications";
	static final String ROUTING_KEY = "sms.requested";

	private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
	private static final int BATCH = 50;
	private static final long CONFIRM_TIMEOUT_MS = 5_000;

	private record Row(byte[] id, String phone, String text, String template, String locale, String kind, byte[] schoolId, Instant createdAt) {
	}

	private final JdbcTemplate jdbc;
	private final TransactionTemplate tx;
	private final RabbitTemplate rabbit;
	private final JsonMapper json;
	private final Clock clock;
	private final boolean keepSentCodes;
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "outbox-relay");
		t.setDaemon(true);
		return t;
	});
	private final AtomicBoolean wakeQueued = new AtomicBoolean();

	OutboxRelay(JdbcTemplate jdbc, TransactionTemplate tx, RabbitTemplate rabbit, JsonMapper json, Clock clock,
			@Value("${drivehub.notifications.keep-sent-codes:false}") boolean keepSentCodes) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.rabbit = rabbit;
		this.json = json;
		this.clock = clock;
		this.keepSentCodes = keepSentCodes;
		// mandatory: an unroutable message is returned to us instead of being dropped (see publish()).
		rabbit.setMandatory(true);
	}

	@Override
	public void wakeUp() {
		if (wakeQueued.compareAndSet(false, true)) {
			worker.execute(() -> {
				wakeQueued.set(false);
				relaySafely();
			});
		}
	}

	@Scheduled(fixedDelayString = "${drivehub.notifications.poll-interval:10s}", initialDelayString = "${drivehub.notifications.poll-interval:10s}")
	void poll() {
		relaySafely();
	}

	private void relaySafely() {
		try {
			relay(clock.instant());
		}
		catch (RuntimeException e) {
			log.error("Outbox relay failed", e);
		}
	}

	/** Publishes everything due at {@code now}; returns how many rows were handed over. */
	synchronized int relay(Instant now) {
		int relayed = 0;
		while (true) {
			Integer n = tx.execute(s -> batch(now));
			if (n == null || n < 0) {
				return relayed;
			}
			relayed += n;
		}
	}

	/** One batch; -1 when there is nothing left, or the broker refused and we should wait for the next poll. */
	private int batch(Instant now) {
		List<Row> rows = jdbc.query("""
				SELECT id, phone, JSON_UNQUOTE(JSON_EXTRACT(params, '$.text')), template_key, locale, kind, school_id, created_at
				FROM notification_outbox
				WHERE status = 'queued' AND send_after <= ?
				ORDER BY send_after LIMIT ? FOR UPDATE SKIP LOCKED""",
				(rs, i) -> new Row(rs.getBytes(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
						rs.getBytes(7), rs.getTimestamp(8).toInstant()),
				Timestamp.from(now), BATCH);
		if (rows.isEmpty()) {
			return -1;
		}
		int relayed = 0;
		for (Row r : rows) {
			try {
				publish(r);
			}
			catch (RuntimeException e) {
				// Rows published so far in this batch are marked and committed; this one and the rest stay queued.
				String error = "relay: " + e.getMessage();
				jdbc.update("UPDATE notification_outbox SET last_error = ? WHERE id = ?", error.length() > 500 ? error.substring(0, 500) : error,
						r.id());
				log.warn("Outbox relay paused, will retry on the next poll: {}", e.getMessage());
				return relayed == 0 ? -1 : relayed;
			}
			jdbc.update("UPDATE notification_outbox SET status = 'sent', attempts = attempts + 1, sent_at = ?, last_error = NULL WHERE id = ?",
					Timestamp.from(clock.instant()), r.id());
			if (!keepSentCodes && OutboxDispatcher.SECRET_TEMPLATES.contains(r.template())) {
				jdbc.update("UPDATE notification_outbox SET params = JSON_SET(params, '$.text', ?) WHERE id = ?",
						r.text().replaceAll("\\d{4,8}", "••••••"), r.id());
			}
			relayed++;
		}
		return relayed;
	}

	private void publish(Row r) {
		String messageId = UuidBytes.from(r.id()).toString();
		// The contract (docs/phase3-design.md, section 4). LinkedHashMap: schoolId may be null.
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("messageId", messageId);
		body.put("phone", r.phone());
		body.put("text", r.text());
		body.put("template", r.template());
		body.put("locale", r.locale());
		body.put("kind", r.kind());
		body.put("schoolId", r.schoolId() == null ? null : UuidBytes.from(r.schoolId()).toString());
		body.put("requestedAt", r.createdAt().toString());

		MessageProperties props = new MessageProperties();
		props.setMessageId(messageId);
		props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
		props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);   // written to disk by the broker
		Message message = new Message(json.writeValueAsBytes(body), props);

		// Correlated publisher confirms (publisher-confirm-type: correlated). Spring AMQP guarantees that a
		// returned (unroutable) message is recorded on its CorrelationData BEFORE the confirm future completes.
		// (A plain ReturnsCallback runs on another thread and can arrive after the confirm: a race that the
		// relay tests caught.)
		CorrelationData correlation = new CorrelationData(messageId);
		rabbit.send(EXCHANGE, ROUTING_KEY, message, correlation);
		CorrelationData.Confirm confirm;
		try {
			confirm = correlation.getFuture().get(CONFIRM_TIMEOUT_MS, TimeUnit.MILLISECONDS);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("interrupted waiting for the broker's confirm", e);
		}
		catch (ExecutionException | TimeoutException e) {
			throw new IllegalStateException("no confirm from the broker within " + CONFIRM_TIMEOUT_MS + " ms", e);
		}
		if (!confirm.ack()) {
			throw new IllegalStateException("broker refused the message: " + confirm.reason());
		}
		if (correlation.getReturned() != null) {
			throw new IllegalStateException("unroutable: no queue is bound to exchange " + EXCHANGE + " for " + ROUTING_KEY + " ("
					+ correlation.getReturned().getReplyText() + ")");
		}
	}

	@PreDestroy
	void stop() {
		worker.shutdown();
	}
}
