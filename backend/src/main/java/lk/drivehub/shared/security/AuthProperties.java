package lk.drivehub.shared.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code drivehub.auth.*}. The JWT secret must be at least 32 bytes; local and test profiles set a
 * development value, every other environment must provide its own.
 */
@ConfigurationProperties("drivehub.auth")
public record AuthProperties(
		String jwtSecret,
		@DefaultValue("drivehub-api") String issuer,
		@DefaultValue("15m") Duration accessTokenTtl,
		@DefaultValue("30d") Duration refreshTokenTtl,
		@DefaultValue("true") boolean cookieSecure,
		@DefaultValue Otp otp,
		@DefaultValue("false") boolean demoAccounts) {

	/**
	 * @param fixedCode when set, every OTP is this code and no random code is generated (local only;
	 *        there is no SMS provider yet)
	 */
	public record Otp(String fixedCode, @DefaultValue("5m") Duration ttl, @DefaultValue("5") int maxAttempts,
			@DefaultValue("3") int maxPerWindow, @DefaultValue("10m") Duration window) {
	}
}
