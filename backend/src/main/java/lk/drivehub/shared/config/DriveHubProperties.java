package lk.drivehub.shared.config;

import java.time.ZoneId;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Application settings under the {@code drivehub.*} prefix. */
@ConfigurationProperties("drivehub")
public record DriveHubProperties(
		@DefaultValue("Asia/Colombo") ZoneId zone,
		@DefaultValue Api api,
		@DefaultValue Cors cors) {

	public record Api(@DefaultValue("/api/v1") String basePath) {
	}

	public record Cors(@DefaultValue List<String> allowedOrigins) {
	}
}
