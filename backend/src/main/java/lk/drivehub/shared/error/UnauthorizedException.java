package lk.drivehub.shared.error;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** Credentials missing or wrong (401), e.g. a bad OTP or an expired refresh token. */
public class UnauthorizedException extends ApiException {

	public UnauthorizedException(String code, String message) {
		super(HttpStatus.UNAUTHORIZED, code, message, Map.of());
	}
}
