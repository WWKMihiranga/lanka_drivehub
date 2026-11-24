package lk.drivehub.notification;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The {@code sms.requested} message, as the core's OutboxRelay publishes it (docs/phase3-design.md, section 4).
 * Unknown fields are ignored, so the core can add fields without breaking this service
 * (the contract rule: add, never rename or remove).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record SmsRequest(String messageId, String phone, String text, String template, String locale, String kind, String schoolId,
		Instant requestedAt) {

	/** What makes a message impossible to process, or null if it's fine. */
	String problem() {
		if (messageId == null || messageId.isBlank()) {
			return "messageId missing";
		}
		if (phone == null || !phone.matches("\\+\\d{8,15}")) {
			return "phone missing or not E.164";
		}
		if (text == null || text.isBlank()) {
			return "text missing";
		}
		return null;
	}
}
