package lk.drivehub.identity.internal;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.UnauthorizedException;
import lk.drivehub.shared.security.AuthProperties;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Grant;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-in. The access token is returned in the body (the frontend keeps it in memory); the refresh
 * token is an HttpOnly cookie scoped to {@code /api/v1/auth}, so scripts can't read it and it is
 * only sent to these endpoints.
 */
@Tag(name = "Auth")
@RestController
class AuthController {

	static final String REFRESH_COOKIE = "dh_refresh";
	private static final String COOKIE_PATH = "/api/v1/auth";

	private final IdentityService identity;
	private final OtpService otp;
	private final AuthProperties props;
	private final java.time.Clock clock;

	AuthController(IdentityService identity, OtpService otp, AuthProperties props, java.time.Clock clock) {
		this.identity = identity;
		this.otp = otp;
		this.props = props;
		this.clock = clock;
	}

	@Operation(summary = "Send a 6-digit sign-in code by SMS")
	@PostMapping("/auth/otp/request")
	ResponseEntity<OtpSent> requestOtp(@Valid @RequestBody OtpRequest req, HttpServletRequest http) {
		String phone = mobile(req.phone());
		long ttl = otp.request(phone, req.purpose() == null ? "login" : req.purpose(), "en", http.getRemoteAddr());
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(new OtpSent(PhoneNumbers.display(phone), ttl));
	}

	@Operation(summary = "Verify the code and sign in (creates the account on first sign-in)")
	@PostMapping("/auth/otp/verify")
	ResponseEntity<Session> verifyOtp(@Valid @RequestBody OtpVerify req, HttpServletRequest http) {
		var issued = identity.signInWithOtp(mobile(req.phone()), req.code(), device(http));
		return session(issued);
	}

	@Operation(summary = "Platform admins: sign in with email and password")
	@PostMapping("/auth/password")
	ResponseEntity<Session> password(@Valid @RequestBody PasswordLogin req, HttpServletRequest http) {
		return session(identity.signInWithPassword(req.email().strip(), req.password(), device(http)));
	}

	@Operation(summary = "New access token from the refresh cookie (rotates the cookie)")
	@PostMapping("/auth/refresh")
	ResponseEntity<Session> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String refresh, HttpServletRequest http) {
		if (refresh == null || refresh.isBlank()) {
			throw new UnauthorizedException("session-expired", "Sign in to continue.");
		}
		try {
			return session(identity.refresh(refresh, device(http)));
		}
		catch (UnauthorizedException e) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(HttpHeaders.SET_COOKIE, clearCookie().toString())
				.body(null);
		}
	}

	@Operation(summary = "Sign out: revokes the refresh token family and clears the cookie")
	@PostMapping("/auth/logout")
	ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String refresh) {
		if (refresh != null && !refresh.isBlank()) {
			identity.signOut(refresh);
		}
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearCookie().toString()).build();
	}

	@Operation(summary = "Who am I: account and memberships")
	@GetMapping("/auth/me")
	Me me(@AuthenticationPrincipal CurrentUser user) {
		return me(user.userId());
	}

	/* ------------------------------------------------------------------ */

	private Me me(UUID userId) {
		UserAccount u = identity.user(userId);
		return new Me(u.getId(), u.displayName(), PhoneNumbers.display(u.phone()), u.email(), u.locale(), identity.grantsOf(userId));
	}

	private ResponseEntity<Session> session(TokenService.Issued issued) {
		var cookie = ResponseCookie.from(REFRESH_COOKIE, issued.refreshToken())
			.httpOnly(true)
			.secure(props.cookieSecure())
			.sameSite("Lax")
			.path(COOKIE_PATH)
			.maxAge(Duration.between(clock.instant(), issued.refreshExpiresAt()))
			.build();
		return ResponseEntity.ok()
			.header(HttpHeaders.SET_COOKIE, cookie.toString())
			.header(HttpHeaders.CACHE_CONTROL, "no-store")
			.body(new Session(issued.accessToken(), "Bearer", issued.expiresIn(), me(issued.userId())));
	}

	private ResponseCookie clearCookie() {
		return ResponseCookie.from(REFRESH_COOKIE, "").httpOnly(true).secure(props.cookieSecure()).sameSite("Lax").path(COOKIE_PATH)
			.maxAge(0).build();
	}

	private static String mobile(String input) {
		return PhoneNumbers.normalizeMobile(input)
			.orElseThrow(() -> new InvalidParameterException("phone", "Enter a Sri Lankan mobile number, e.g. 077 123 4567."));
	}

	private static String device(HttpServletRequest http) {
		String ua = http.getHeader(HttpHeaders.USER_AGENT);
		return ua == null ? null : ua.substring(0, Math.min(120, ua.length()));
	}

	record OtpRequest(@NotBlank String phone, @Pattern(regexp = "login|enrol|claim") String purpose) {
	}

	record OtpSent(String phone, long expiresInSeconds) {
	}

	record OtpVerify(@NotBlank String phone, @NotBlank @Pattern(regexp = "\\d{6}", message = "Enter the 6-digit code.") String code) {
	}

	record PasswordLogin(@NotBlank @Email String email, @NotBlank String password) {
	}

	record Me(UUID id, String name, String phone, String email, String locale, List<Grant> grants) {
	}

	record Session(String accessToken, String tokenType, long expiresIn, Me user) {
	}
}
