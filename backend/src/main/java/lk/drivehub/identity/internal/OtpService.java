package lk.drivehub.identity.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.error.TooManyRequestsException;
import lk.drivehub.shared.error.UnauthorizedException;
import lk.drivehub.shared.security.AuthProperties;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Six-digit SMS codes. Stored as HMAC-SHA256 (never in clear), valid for 5 minutes, 5 attempts,
 * at most 3 requests per phone per 10 minutes. With {@code drivehub.auth.otp.fixed-code} set
 * (local only) the code is always that value; the SMS is still "sent" through the log gateway.
 */
@Service
class OtpService {

	private final OtpChallengeRepository challenges;
	private final Notifier sms;
	private final AuthProperties props;
	private final Clock clock;
	private final SecureRandom random = new SecureRandom();
	private final byte[] hmacKey;

	OtpService(OtpChallengeRepository challenges, Notifier sms, AuthProperties props, Clock clock) {
		this.challenges = challenges;
		this.sms = sms;
		this.props = props;
		this.clock = clock;
		this.hmacKey = ("otp:" + props.jwtSecret()).getBytes(StandardCharsets.UTF_8);
	}

	@Transactional
	long request(String phone, String purpose, String locale, String ip) {
		Instant now = clock.instant();
		var otp = props.otp();
		long recent = challenges.countByPhoneAndCreatedAtAfter(phone, now.minus(otp.window()));
		if (recent >= otp.maxPerWindow()) {
			throw new TooManyRequestsException("otp-rate-limited", "Too many codes requested. Try again in a few minutes.",
					otp.window().toSeconds());
		}
		String code = StringUtils.hasText(otp.fixedCode()) ? otp.fixedCode() : "%06d".formatted(random.nextInt(1_000_000));
		challenges.save(new OtpChallenge(phone, purpose, hash(phone, code), now, now.plus(otp.ttl()), ip));
		sms.sms(Sms.to(phone, "auth.otp").locale(locale).param("code", code).param("minutes", otp.ttl().toMinutes()));
		return otp.ttl().toSeconds();
	}

	/** Consumes the latest code for this phone, or throws 401. Wrong attempts are counted. */
	@Transactional(noRollbackFor = UnauthorizedException.class)
	void verify(String phone, String code) {
		Instant now = clock.instant();
		var challenge = challenges.findFirstByPhoneOrderByCreatedAtDesc(phone)
			.filter(c -> c.usable(now, props.otp().maxAttempts()))
			.orElseThrow(() -> new UnauthorizedException("otp-expired", "That code has expired. Request a new one."));
		if (!MessageDigest.isEqual(challenge.codeHash().getBytes(StandardCharsets.UTF_8),
				hash(phone, code).getBytes(StandardCharsets.UTF_8))) {
			challenge.failedAttempt();
			throw new UnauthorizedException("otp-invalid", "That code doesn't match.");
		}
		challenge.consume(now);
	}

	private String hash(String phone, String code) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal((phone + ":" + code).getBytes(StandardCharsets.UTF_8)));
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}
