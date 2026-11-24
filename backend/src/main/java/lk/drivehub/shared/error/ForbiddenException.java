package lk.drivehub.shared.error;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** Signed in, but not allowed to do this (403). */
public class ForbiddenException extends ApiException {

	public ForbiddenException(String message) {
		super(HttpStatus.FORBIDDEN, "forbidden", message, Map.of());
	}
}
