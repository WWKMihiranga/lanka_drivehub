package lk.drivehub.notifications.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stand-in until an SMS provider is contracted: "delivers" by writing to the log. The outbox row is
 * then marked sent, so the local inbox page ({@code /api/v1/dev/inbox}) and Adminer show it.
 */
@Component
@ConditionalOnProperty(name = "drivehub.sms.gateway", havingValue = "log", matchIfMissing = true)
class LogSmsGateway implements SmsGateway {

	private static final Logger log = LoggerFactory.getLogger("drivehub.sms");

	@Override
	public void deliver(String phone, String text) {
		log.info("SMS to {}: {}", phone, text);
	}
}
