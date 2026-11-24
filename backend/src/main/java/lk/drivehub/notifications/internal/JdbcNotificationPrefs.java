package lk.drivehub.notifications.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import lk.drivehub.notifications.NotificationPrefs;
import lk.drivehub.notifications.SmsUsage;
import lk.drivehub.shared.persistence.UuidBytes;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class JdbcNotificationPrefs implements NotificationPrefs, SmsUsage {

	private final JdbcTemplate jdbc;
	private final Clock clock;

	JdbcNotificationPrefs(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Override
	public Prefs of(UUID userId) {
		boolean[] p = { true, false }; // defaults: SMS reminders on, WhatsApp off
		jdbc.query("SELECT channel, enabled FROM notification_pref WHERE user_id = ?", rs -> {
			switch (rs.getString(1)) {
				case "sms" -> p[0] = rs.getBoolean(2);
				case "whatsapp" -> p[1] = rs.getBoolean(2);
				default -> {
				}
			}
		}, UuidBytes.of(userId));
		return new Prefs(p[0], p[1]);
	}

	@Transactional
	void save(UUID userId, Prefs prefs) {
		var now = Timestamp.from(clock.instant());
		for (var e : java.util.Map.of("sms", prefs.sms(), "whatsapp", prefs.whatsapp()).entrySet()) {
			jdbc.update("""
					INSERT INTO notification_pref (user_id, channel, enabled, updated_at) VALUES (?, ?, ?, ?)
					ON DUPLICATE KEY UPDATE enabled = VALUES(enabled), updated_at = VALUES(updated_at)""", UuidBytes.of(userId), e.getKey(),
					e.getValue(), now);
		}
	}

	@Override
	@Transactional
	public void forget(UUID userId) {
		jdbc.update("DELETE FROM notification_pref WHERE user_id = ?", UuidBytes.of(userId));
	}

	@Override
	public long sentBetween(Instant from, Instant to) {
		Long n = jdbc.queryForObject("""
				SELECT COUNT(*) FROM notification_outbox
				WHERE channel = 'sms' AND status IN ('queued', 'sent') AND created_at >= ? AND created_at < ?""", Long.class,
				Timestamp.from(from), Timestamp.from(to));
		return n == null ? 0 : n;
	}
}
