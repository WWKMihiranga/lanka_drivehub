package lk.drivehub.shared.web;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Requests per client IP per minute ({@code drivehub.rate-limit.*}). Sign-in and public forms
 * get tight limits; everything else a generous one that only stops runaway scripts. The per-phone
 * OTP limit (identity) applies on top.
 */
@ConfigurationProperties("drivehub.rate-limit")
public record RateLimitProperties(
		@DefaultValue("true") boolean enabled,
		@DefaultValue("30") int authPerMinute,
		@DefaultValue("10") int publicWritesPerMinute,
		@DefaultValue("600") int apiPerMinute,
		/** Read the client IP from X-Forwarded-For (only behind a proxy you control). */
		@DefaultValue("false") boolean trustForwardedFor) {
}
