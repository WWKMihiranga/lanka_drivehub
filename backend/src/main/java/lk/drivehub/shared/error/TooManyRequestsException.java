package lk.drivehub.shared.error;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** Rate limit hit (429), e.g. too many OTP requests for one phone. */
public class TooManyRequestsException extends ApiException {

	public TooManyRequestsException(String code, String message, long retryAfterSeconds) {
		super(HttpStatus.TOO_MANY_REQUESTS, code, message, Map.of("retryAfterSeconds", retryAfterSeconds));
	}
}
