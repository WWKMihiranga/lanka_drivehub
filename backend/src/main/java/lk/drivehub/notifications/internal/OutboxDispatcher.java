package lk.drivehub.notifications.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends queued outbox rows. Woken right after a transaction that queued a message commits, and
 * also polls (catches messages scheduled for later and retries). Rows are claimed with
 * {@code FOR UPDATE SKIP LOCKED}, so several instances never send the same row. A failed send is
 * retried after 1, 5 and 25 minutes, then marked {@code failed}.
 * <p>
 * Active with {@code drivehub.notifications.delivery=local} (the default). With {@code broker},
 * {@link OutboxRelay} hands the rows to notification-service instead (see docs/phase3-design.md).
 */
@Component
@ConditionalOnProperty(name = "drivehub.notifications.delivery", havingValue = "local", matchIfMissing = true)
class OutboxDispatcher implements OutboxWorker {

	private static final Logger log = LoggerFactory.getLogger(OutboxDispatcher.class);
	static final int MAX_ATTEMPTS = 4;
	private static final int BATCH = 50;

	private record Row(byte[] id, String phone, String text, int attempts, String template) {
	}

	/** Templates whose text holds a secret; blanked once sent unless drivehub.notifications.keep-sent-codes. */
	static final java.util.Set<String> SECRET_TEMPLATES = java.util.Set.of("auth.otp");

	private final JdbcTemplate jdbc;
	private final TransactionTemplate tx;
	private final SmsGateway gateway;
	private final Clock clock;
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "sms-dispatch");
		t.setDaemon(true);
		return t;
	});
	private final AtomicBoolean wakeQueued = new AtomicBoolean();
	private final boolean keepSentCodes;

	OutboxDispatcher(JdbcTemplate jdbc, TransactionTemplate tx, SmsGateway gateway, Clock clock,
			@org.springframework.beans.factory.annotation.Value("${drivehub.notifications.keep-sent-codes:false}") boolean keepSentCodes) {
		this.keepSentCodes = keepSentCodes;
		this.jdbc = jdbc;
		this.tx = tx;
		this.gateway = gateway;
		this.clock = clock;
	}

	/** Coalesces wake-ups: at most one extra pass waits behind the running one. */
	@Override
	public void wakeUp() {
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

	/** Sends everything due at {@code now}; returns how many were sent. */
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

	/** One batch; -1 when there was nothing left to claim. */
	private int batch(Instant now) {
		List<Row> rows = jdbc.query("""
				SELECT id, phone, JSON_UNQUOTE(JSON_EXTRACT(params, '$.text')), attempts, template_key FROM notification_outbox
				WHERE status = 'queued' AND send_after <= ?
				ORDER BY send_after LIMIT ? FOR UPDATE SKIP LOCKED""", (rs, i) -> new Row(rs.getBytes(1), rs.getString(2), rs.getString(3),
						rs.getInt(4), rs.getString(5)), Timestamp.from(now), BATCH);
		if (rows.isEmpty()) {
			return -1;
		}
		int sent = 0;
		for (Row r : rows) {
			int attempts = r.attempts() + 1;
			try {
				gateway.deliver(r.phone(), r.text());
				jdbc.update("UPDATE notification_outbox SET status = 'sent', attempts = ?, sent_at = ?, last_error = NULL WHERE id = ?", attempts,
						Timestamp.from(clock.instant()), r.id());
				if (!keepSentCodes && SECRET_TEMPLATES.contains(r.template())) {
					jdbc.update("UPDATE notification_outbox SET params = JSON_SET(params, '$.text', ?) WHERE id = ?",
							r.text().replaceAll("\\d{4,8}", "••••••"), r.id());
				}
				sent++;
			}
			catch (Exception e) {
				String error = String.valueOf(e.getMessage());
				error = error.length() > 500 ? error.substring(0, 500) : error;
				if (attempts >= MAX_ATTEMPTS) {
					jdbc.update("UPDATE notification_outbox SET status = 'failed', attempts = ?, last_error = ? WHERE id = ?", attempts, error, r.id());
					log.warn("SMS to {} failed for good: {}", r.phone(), error);
				}
				else {
					Duration wait = Duration.ofMinutes((long) Math.pow(5, attempts - 1));
					jdbc.update("UPDATE notification_outbox SET attempts = ?, last_error = ?, send_after = ? WHERE id = ?", attempts, error,
							Timestamp.from(now.plus(wait)), r.id());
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
