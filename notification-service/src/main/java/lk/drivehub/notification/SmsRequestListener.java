package lk.drivehub.notification;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Intake: stores each {@code sms.requested} message in {@code sms_message}; {@link SmsDispatcher}
 * sends it. Kept small and fast on purpose: the message is acknowledged as soon as it is safely in
 * our own database, and slow SMS-provider calls never hold up the queue.
 * <p>
 * Outcomes:
 * <ul>
 * <li>stored: acknowledged (the broker deletes it)</li>
 * <li>duplicate {@code messageId} (the core may publish twice, at-least-once): acknowledged, nothing stored.
 * This is the <b>idempotent consumer</b></li>
 * <li>unparseable or invalid: rejected without requeue, so RabbitMQ moves it to the dead-letter queue</li>
 * <li>database down: exception, so the listener retries with back-off (application.yml), then dead-letters</li>
 * </ul>
 */
@Component
class SmsRequestListener {

	private static final Logger log = LoggerFactory.getLogger(SmsRequestListener.class);

	private final JdbcTemplate jdbc;
	private final JsonMapper json;
	private final Clock clock;
	private final SmsDispatcher dispatcher;

	SmsRequestListener(JdbcTemplate jdbc, JsonMapper json, Clock clock, SmsDispatcher dispatcher) {
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
		this.dispatcher = dispatcher;
	}

	@RabbitListener(queues = RabbitTopology.QUEUE)
	void onMessage(Message message) {
		SmsRequest request;
		try {
			request = json.readValue(message.getBody(), SmsRequest.class);
		}
		catch (JacksonException e) {
			throw new AmqpRejectAndDontRequeueException("not a valid sms.requested message: " + e.getOriginalMessage());
		}
		String problem = request.problem();
		if (problem != null) {
			throw new AmqpRejectAndDontRequeueException("invalid sms.requested message: " + problem);
		}

		Instant now = clock.instant();
		// INSERT IGNORE + primary key on message_id: a redelivered or re-published message changes nothing.
		int inserted = jdbc.update("""
				INSERT IGNORE INTO sms_message (message_id, phone, text, template, locale, kind, school_id, requested_at, received_at,
				    status, attempts, send_after)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'queued', 0, ?)""", request.messageId(), request.phone(), request.text(), request.template(),
				request.locale(), request.kind(), request.schoolId(), request.requestedAt() == null ? null : Timestamp.from(request.requestedAt()),
				Timestamp.from(now), Timestamp.from(now));
		if (inserted == 0) {
			log.info("Duplicate sms.requested {} ignored", request.messageId());
			return;
		}
		dispatcher.wakeUp();
	}
}
