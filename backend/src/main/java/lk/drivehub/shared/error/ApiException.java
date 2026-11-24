package lk.drivehub.shared.error;

import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * Base for errors the API reports on purpose. Rendered as RFC 7807 problem details with
 * {@code type = https://api.drivehub.lk/problems/<code>} plus any {@link #properties()}.
 */
public abstract class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final String code;
	private final transient Map<String, Object> properties;

	protected ApiException(HttpStatus status, String code, String message, Map<String, Object> properties) {
		super(message);
		this.status = status;
		this.code = code;
		this.properties = properties == null ? Map.of() : Map.copyOf(properties);
	}

	public HttpStatus status() {
		return status;
	}

	/** Stable, kebab-case machine code, e.g. {@code slot-unavailable}. */
	public String code() {
		return code;
	}

	public Map<String, Object> properties() {
		return properties;
	}
}
