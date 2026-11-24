package lk.drivehub.shared.jobs;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on the {@code @Scheduled} triggers of every job ({@code drivehub.jobs.enabled}, default
 * true). Tests switch it off and run passes themselves through {@link JobRunner}.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "drivehub.jobs.enabled", havingValue = "true", matchIfMissing = true)
class JobsConfig {
}
