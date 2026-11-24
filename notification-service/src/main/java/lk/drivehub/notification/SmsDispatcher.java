package lk.drivehub.notification;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.annotation.PreDestroy;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Delivery: sends queued {@code sms_message} rows through the {@link SmsGateway}. Moved here from
 * the core's OutboxDispatcher with the same rules: rows are claimed with {@code FOR UPDATE SKIP LOCKED}
 * (several pods never send the same row), a failed send is retried after 1, 5 and 25 minutes, then
 * marked {@code failed}, and sign-in codes are blanked once sent unless {@code keep-sent-codes}.
 * <p>
 * Metrics: {@code drivehub_sms_delivered_total}, {@code drivehub_sms_retried_total},
 * {@code drivehub_sms_failed_total} (gave up) and {@code drivehub_sms_queued} (waiting in our table).
 */
@Component
class SmsDispatcher {

	private static final Logger log = LoggerFactory.getLogger(SmsDispatcher.class);
	static final int MAX_ATTEMPTS = 4;
	private static final int BATCH = 50;
	/** Templates whose text holds a secret. */
	private static final Set<String> SECRET_TEMPLATES = Set.of("auth.otp");

	private record Row(String id, String phone, String text, int attempts, String template) {
	}

	private final JdbcTemplate jdbc;
	private final TransactionTemplate tx;
	private final SmsGateway gateway;
	private final Clock clock;
	private final boolean keepSentCodes;
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "sms-dispatch");
		t.setDaemon(true);
		return t;
	});
	private final AtomicBoolean wakeQueued = new AtomicBoolean();
	private final Counter delivered;
	private final Counter retried;
	private final Counter failed;

	SmsDispatcher(JdbcTemplate jdbc, TransactionTemplate tx, SmsGateway gateway, Clock clock, MeterRegistry meters,
			@Value("${drivehub.notifications.keep-sent-codes:false}") boolean keepSentCodes) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.gateway = gateway;
		this.clock = clock;
		this.keepSentCodes = keepSentCodes;
		this.delivered = Counter.builder("drivehub.sms.delivered").description("SMS handed to the provider").register(meters);
		this.retried = Counter.builder("drivehub.sms.retried").description("Failed sends that will be retried").register(meters);
		this.failed = Counter.builder("drivehub.sms.failed").description("SMS given up after the last attempt").register(meters);
		Gauge.builder("drivehub.sms.queued", jdbc,
				j -> j.queryForObject("SELECT COUNT(*) FROM sms_message WHERE status = 'queued'", Long.class))
			.description("SMS waiting for delivery or a retry (same value on every pod: use max())")
			.register(meters);
	}

	/** Coalesces wake-ups: at most one extra pass waits behind the running one. */
	void wakeUp() {
		if (wakeQueued.compareAndSet(false, true)) {
			worker.execute(() -> {
				wakeQueued.set(false);
				dispatchSafely();
			});
		}
	}

	@Scheduled(fixedDelayString = "${drivehub.notifications.poll-interval:10s}", initialDelayString = "${drivehub.notifications.poll-interval:10s}")
	void poll() {
		dispatchSafely();
	}

	private void dispatchSafely() {
		try {
			dispatch(clock.instant());
		}
		catch (RuntimeException e) {
			log.error("SMS dispatch failed", e);
		}
	}

	synchronized int dispatch(Instant now) {
		int sent = 0;
		while (true) {
			Integer n = tx.execute(s -> batch(now));
			if (n == null || n < 0) {
				return sent;
			}
			sent += n;
		}
	}

	private int batch(Instant now) {
		List<Row> rows = jdbc.query("""
				SELECT message_id, phone, text, attempts, template FROM sms_message
				WHERE status = 'queued' AND send_after <= ?
				ORDER BY send_after LIMIT ? FOR UPDATE SKIP LOCKED""",
				(rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getString(5)), Timestamp.from(now), BATCH);
		if (rows.isEmpty()) {
			return -1;
		}
		int sent = 0;
		for (Row r : rows) {
			int attempts = r.attempts() + 1;
			try {
				gateway.deliver(r.phone(), r.text());
				jdbc.update("UPDATE sms_message SET status = 'sent', attempts = ?, sent_at = ?, last_error = NULL WHERE message_id = ?", attempts,
						Timestamp.from(clock.instant()), r.id());
				if (!keepSentCodes && SECRET_TEMPLATES.contains(r.template())) {
					jdbc.update("UPDATE sms_message SET text = ? WHERE message_id = ?", r.text().replaceAll("\\d{4,8}", "••••••"), r.id());
				}
				sent++;
				delivered.increment();
			}
			catch (Exception e) {
				String error = String.valueOf(e.getMessage());
				error = error.length() > 500 ? error.substring(0, 500) : error;
				if (attempts >= MAX_ATTEMPTS) {
					jdbc.update("UPDATE sms_message SET status = 'failed', attempts = ?, last_error = ? WHERE message_id = ?", attempts, error, r.id());
					log.warn("SMS to {} failed for good: {}", r.phone(), error);
					failed.increment();
				}
				else {
					Duration wait = Duration.ofMinutes((long) Math.pow(5, attempts - 1));
					jdbc.update("UPDATE sms_message SET attempts = ?, last_error = ?, send_after = ? WHERE message_id = ?", attempts, error,
							Timestamp.from(now.plus(wait)), r.id());
					retried.increment();
				}
			}
		}
		return sent;
	}

	@PreDestroy
	void stop() {
		worker.shutdown();
	}
}
