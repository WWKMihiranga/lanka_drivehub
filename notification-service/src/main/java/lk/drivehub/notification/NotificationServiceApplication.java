package lk.drivehub.notification;

import java.time.Clock;
import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * notification-service: delivers the SMS the DriveHub core asks for.
 *
 * <pre>
 *  core OutboxRelay ──sms.requested──▶ [exchange drivehub.notifications] ──▶ [queue notification-service.sms]
 *                                                                               │
 *                                         SmsRequestListener: store in sms_message (idempotent) ◀┘
 *                                         SmsDispatcher:      send via SmsGateway, retry 1/5/25 min
 * </pre>
 *
 * Owns database {@code notifications}; never touches the core's database. Contract and guarantees:
 * ../docs/phase3-design.md.
 */
@SpringBootApplication
@EnableScheduling
public class NotificationServiceApplication {

	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));   // same rule as the core: store and compute instants in UTC
		SpringApplication.run(NotificationServiceApplication.class, args);
	}

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}
}
