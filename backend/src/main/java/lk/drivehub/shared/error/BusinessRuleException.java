package lk.drivehub.shared.error;

import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * A request that is well-formed but breaks a business rule (422), e.g. a lesson slot that
 * clashes. {@code properties} carry the machine-readable detail the frontend needs, such as
 * {@code problems: ["instructor_busy"]} matching the UI's {@code SlotProblem} codes.
 */
public class BusinessRuleException extends ApiException {

	public BusinessRuleException(String code, String message, Map<String, Object> properties) {
		super(HttpStatus.UNPROCESSABLE_CONTENT, code, message, properties);
	}

	public BusinessRuleException(String code, String message) {
		this(code, message, Map.of());
	}
}
