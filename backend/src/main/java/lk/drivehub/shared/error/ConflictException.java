package lk.drivehub.shared.error;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** The request conflicts with the current state (409), e.g. a duplicate or a stale version. */
public class ConflictException extends ApiException {

	public ConflictException(String code, String message) {
		super(HttpStatus.CONFLICT, code, message, Map.of());
	}
}
