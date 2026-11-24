package lk.drivehub.shared.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Instants are stored in UTC. Business rules ("today", "this month", Sunday closures)
 * use {@link BusinessZone}. Always inject the {@link Clock}; never call {@code Instant.now()}
 * directly, so tests can fix the time.
 */
@Configuration(proxyBeanMethods = false)
class TimeConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

	@Bean
	BusinessZone businessZone(DriveHubProperties props) {
		return new BusinessZone(props.zone());
	}
}
