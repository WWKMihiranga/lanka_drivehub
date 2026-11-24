package lk.drivehub.identity.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.shared.error.UnauthorizedException;
import lk.drivehub.shared.security.AuthProperties;
import lk.drivehub.shared.security.Grant;
import lk.drivehub.shared.security.TokenClaims;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Access tokens: JWT, 15 minutes, grants re-read from the database on every issue.
 * Refresh tokens: opaque, 30 days, rotated on every use; presenting an already-rotated token
 * revokes its whole family (stolen-token detection).
 */
@Service
class TokenService {

	record Issued(UUID userId, String accessToken, long expiresIn, String refreshToken, Instant refreshExpiresAt) {
	}

	record Rotated(UUID userId, UUID familyId) {
	}

	private final JwtEncoder encoder;
	private final RefreshTokenRepository refreshTokens;
	private final MembershipRepository memberships;
	private final AuthProperties props;
	private final Clock clock;
	private final SecureRandom random = new SecureRandom();

	TokenService(JwtEncoder encoder, RefreshTokenRepository refreshTokens, MembershipRepository memberships, AuthProperties props,
			Clock clock) {
		this.encoder = encoder;
		this.refreshTokens = refreshTokens;
		this.memberships = memberships;
		this.props = props;
		this.clock = clock;
	}

	@Transactional
	Issued issue(UserAccount user, String device) {
		return issue(user, UUID.randomUUID(), device);
	}

	/** Revokes a valid refresh token so a successor can be issued in the same family. */
	@Transactional(noRollbackFor = UnauthorizedException.class)
	Rotated rotate(String presented) {
		Instant now = clock.instant();
		RefreshToken token = refreshTokens.findByTokenHash(sha256(presented))
			.orElseThrow(() -> new UnauthorizedException("session-expired", "Your session has ended. Sign in again."));
		if (token.revoked()) {
			refreshTokens.revokeFamily(token.familyId(), now); // reuse of a rotated token
			throw new UnauthorizedException("session-expired", "Your session has ended. Sign in again.");
		}
		if (!token.active(now)) {
			throw new UnauthorizedException("session-expired", "Your session has ended. Sign in again.");
		}
		token.revoke(now);
		return new Rotated(token.userId(), token.familyId());
	}

	@Transactional
	Issued issue(UserAccount user, UUID family, String device) {
		Instant now = clock.instant();
		List<Map<String, Object>> grants = memberships.findByUserIdOrderByCreatedAtAsc(user.getId()).stream()
			.map(MembershipRow::toGrant).map(TokenService::claim).toList();
		var claims = JwtClaimsSet.builder()
			.issuer(props.issuer())
			.subject(user.getId().toString())
			.issuedAt(now)
			.expiresAt(now.plus(props.accessTokenTtl()))
			.claim(TokenClaims.NAME, user.displayName())
			.claim(TokenClaims.GRANTS, grants)
			.build();
		String access = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

		byte[] raw = new byte[32];
		random.nextBytes(raw);
		String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
		Instant refreshExpires = now.plus(props.refreshTokenTtl());
		refreshTokens.save(new RefreshToken(user.getId(), sha256(refresh), family, device, now, refreshExpires));
		return new Issued(user.getId(), access, props.accessTokenTtl().toSeconds(), refresh, refreshExpires);
	}

	@Transactional
	void revoke(String presented) {
		refreshTokens.findByTokenHash(sha256(presented)).ifPresent(t -> refreshTokens.revokeFamily(t.familyId(), clock.instant()));
	}

	private static Map<String, Object> claim(Grant g) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("role", g.role().name());
		if (g.schoolId() != null) {
			m.put("schoolId", g.schoolId().toString());
		}
		if (g.studentId() != null) {
			m.put("studentId", g.studentId().toString());
		}
		if (g.instructorId() != null) {
			m.put("instructorId", g.instructorId().toString());
		}
		return m;
	}

	static String sha256(String s) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}
