package lk.drivehub.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Delivers one rendered SMS; throw to have the dispatcher retry later. A real provider adapter
 * (e.g. Notify.lk, Dialog) is another implementation selected with {@code drivehub.sms.gateway},
 * and this service is now the only place that would change.
 */
interface SmsGateway {

	void deliver(String phoneE164, String text) throws Exception;

	/** Stand-in until an SMS provider is contracted: "delivers" by writing to the log. */
	@Component
	@ConditionalOnProperty(name = "drivehub.sms.gateway", havingValue = "log", matchIfMissing = true)
	class Log implements SmsGateway {

		private static final Logger log = LoggerFactory.getLogger("drivehub.sms");

		@Override
		public void deliver(String phone, String text) {
			log.info("SMS to {}: {}", phone, text);
		}
	}
}
