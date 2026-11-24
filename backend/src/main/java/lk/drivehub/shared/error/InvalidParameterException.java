package lk.drivehub.shared.error;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** A query or path parameter has a value the endpoint doesn't accept (400). */
public class InvalidParameterException extends ApiException {

	public InvalidParameterException(String parameter, String message) {
		super(HttpStatus.BAD_REQUEST, "invalid-parameter", message, Map.of("parameter", parameter));
	}
}
