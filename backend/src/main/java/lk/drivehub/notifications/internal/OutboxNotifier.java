package lk.drivehub.notifications.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.persistence.UuidBytes;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import tools.jackson.databind.json.JsonMapper;

/**
 * Renders the template and writes the outbox row in the caller's transaction. Reminders that the
 * person opted out of, or that exceed the school's allowance, are written as {@code skipped} with
 * the reason, so staff can see why nothing went out.
 */
@Service
class OutboxNotifier implements Notifier {

	private final JdbcTemplate jdbc;
	private final JsonMapper json;
	private final Clock clock;
	private final Templates templates;
	private final JdbcNotificationPrefs prefs;
	private final SmsAllowance allowance;
	private final OutboxDispatcher dispatcher;

	OutboxNotifier(JdbcTemplate jdbc, JsonMapper json, Clock clock, Templates templates, JdbcNotificationPrefs prefs, SmsAllowance allowance,
			OutboxDispatcher dispatcher) {
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
		this.templates = templates;
		this.prefs = prefs;
		this.allowance = allowance;
		this.dispatcher = dispatcher;
	}

	@Override
	@Transactional
	public Outcome sms(Sms m) {
		if (m.phone() == null || m.phone().isBlank()) {
			throw new IllegalArgumentException("SMS needs a phone number");
		}
		Instant now = clock.instant();
		String text = templates.render(m.template(), m.locale(), m.params());
		Outcome outcome = Outcome.QUEUED;
		if (m.kind() == Sms.Kind.REMINDER && m.userId() != null && !prefs.of(m.userId()).sms()) {
			outcome = Outcome.OPTED_OUT;
		}
		else if ((m.kind() == Sms.Kind.REMINDER || m.kind() == Sms.Kind.SCHOOL) && m.schoolId() != null && allowance.exhausted(m.schoolId(), now)) {
			outcome = Outcome.OVER_ALLOWANCE;
		}
		String status = outcome == Outcome.QUEUED ? "queued" : "skipped";
		String reason = switch (outcome) {
			case OPTED_OUT -> "opted-out";
			case OVER_ALLOWANCE -> "over-allowance";
			default -> null;
		};
		Instant sendAfter = m.sendAfter() == null || m.sendAfter().isBefore(now) ? now : m.sendAfter();
		try {
			jdbc.update("""
					INSERT INTO notification_outbox (id, user_id, phone, channel, kind, template_key, locale, params, status, attempts,
					    last_error, send_after, dedupe_key, school_id, created_at)
					VALUES (?, ?, ?, 'sms', ?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?)""", UuidBytes.of(UUID.randomUUID()), UuidBytes.of(m.userId()), m.phone(),
					m.kind().db(), m.template(), Templates.LOCALES.contains(m.locale()) ? m.locale() : "en",
					json.writeValueAsString(Map.of("text", text, "params", stored(m.params()))), status, reason, Timestamp.from(sendAfter), m.dedupeKey(),
					UuidBytes.of(m.schoolId()), Timestamp.from(now));
		}
		catch (DuplicateKeyException e) {
			return Outcome.DUPLICATE;
		}
		if (outcome == Outcome.QUEUED && !sendAfter.isAfter(now)) {
			afterCommit(dispatcher::wakeUp);
		}
		return outcome;
	}

	/** Parameters kept for audit, without secrets (the sign-in code). */
	private static Map<String, Object> stored(Map<String, Object> params) {
		if (!params.containsKey("code")) {
			return params;
		}
		Map<String, Object> copy = new java.util.LinkedHashMap<>(params);
		copy.remove("code");
		return copy;
	}

	private static void afterCommit(Runnable r) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					r.run();
				}
			});
		}
		else {
			r.run();
		}
	}
}
