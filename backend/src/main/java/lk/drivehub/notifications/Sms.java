package lk.drivehub.notifications;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One SMS to queue. The text comes from a template ({@code templates_<locale>.properties}) filled
 * with {@link #params()}: numbers print as rupee amounts, {@code Instant}/{@code LocalDate} in
 * Asia/Colombo in the message's language, and a {@link Phrase} is itself looked up in the
 * templates (e.g. a stage name), so the whole message is translated.
 *
 * <pre>{@code
 * notifier.sms(Sms.to(phone, "payment.receipt").locale("si").param("amount", amount)
 *     .school(schoolId).kind(Sms.Kind.TRANSACTIONAL));
 * }</pre>
 */
public record Sms(String phone, String template, String locale, Map<String, Object> params, Kind kind, UUID schoolId, UUID userId,
		String dedupeKey, Instant sendAfter) {

	/** See V1_25 for what each kind is allowed to do. */
	public enum Kind {
		/** Codes, receipts, booking changes: always sent, never counted. */
		TRANSACTIONAL,
		/** Automatic reminders: skipped if the person turned SMS reminders off or the school is out of SMS. */
		REMINDER,
		/** Sent by school staff: skipped when the school is out of SMS for the month. */
		SCHOOL,
		/** Alerts to school staff: counted, never blocked. */
		STAFF;

		public String db() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** A translatable fragment, looked up in the same template files. */
	public record Phrase(String key) {
	}

	public static Sms to(String phoneE164, String template) {
		return new Sms(phoneE164, template, "en", Map.of(), Kind.TRANSACTIONAL, null, null, null, null);
	}

	public Sms locale(String l) {
		return new Sms(phone, template, l == null ? "en" : l, params, kind, schoolId, userId, dedupeKey, sendAfter);
	}

	public Sms param(String key, Object value) {
		Map<String, Object> p = new LinkedHashMap<>(params);
		p.put(key, value);
		return new Sms(phone, template, locale, Map.copyOf(p), kind, schoolId, userId, dedupeKey, sendAfter);
	}

	public Sms kind(Kind k) {
		return new Sms(phone, template, locale, params, k, schoolId, userId, dedupeKey, sendAfter);
	}

	/** The school the message is sent for (allowance, admin usage figures). */
	public Sms school(UUID id) {
		return new Sms(phone, template, locale, params, kind, id, userId, dedupeKey, sendAfter);
	}

	/** The recipient's account, if they have one (their SMS reminder preference). */
	public Sms user(UUID id) {
		return new Sms(phone, template, locale, params, kind, schoolId, id, dedupeKey, sendAfter);
	}

	/** A message with the same key is never queued twice (reminder jobs rely on this). */
	public Sms dedupe(String key) {
		return new Sms(phone, template, locale, params, kind, schoolId, userId, key, sendAfter);
	}

	public Sms after(Instant t) {
		return new Sms(phone, template, locale, params, kind, schoolId, userId, dedupeKey, t);
	}
}
