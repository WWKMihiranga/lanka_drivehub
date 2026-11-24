package lk.drivehub.notifications.internal;

import java.sql.Timestamp;
import java.time.Clock;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Outbox health as metrics (Prometheus scrapes them from /actuator/prometheus):
 * <ul>
 * <li>{@code drivehub_outbox_queued}: messages due now and not yet sent/relayed. Normally 0. A number that
 * keeps growing means delivery is stuck (broker down, relay failing, notification-service missing).</li>
 * <li>{@code drivehub_outbox_oldest_due_seconds}: how long the oldest due message has been waiting. The
 * better alert: "SMS older than 2 minutes" matters to users, a count of 3 may not.</li>
 * </ul>
 * Both are read from the database at scrape time (every 30 s), so every backend pod reports the same
 * value: use {@code max()} in queries, not {@code sum()}.
 */
@Component
class OutboxMetrics implements MeterBinder {

	private final JdbcTemplate jdbc;
	private final Clock clock;

	OutboxMetrics(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Override
	public void bindTo(MeterRegistry registry) {
		Gauge.builder("drivehub.outbox.queued", this, OutboxMetrics::queued)
			.description("Outbox messages due and not yet sent or relayed")
			.register(registry);
		Gauge.builder("drivehub.outbox.oldest.due", this, OutboxMetrics::oldestDueSeconds)
			.description("Age of the oldest due outbox message")
			.baseUnit("seconds")
			.register(registry);
	}

	private double queued() {
		Long n = jdbc.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE status = 'queued' AND send_after <= ?", Long.class,
				Timestamp.from(clock.instant()));
		return n == null ? 0 : n;
	}

	private double oldestDueSeconds() {
		Timestamp oldest = jdbc.queryForObject("SELECT MIN(send_after) FROM notification_outbox WHERE status = 'queued' AND send_after <= ?",
				Timestamp.class, Timestamp.from(clock.instant()));
		return oldest == null ? 0 : Math.max(0, (clock.millis() - oldest.getTime()) / 1000.0);
	}
}
