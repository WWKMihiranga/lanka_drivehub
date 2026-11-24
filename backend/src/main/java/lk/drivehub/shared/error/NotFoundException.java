package lk.drivehub.shared.error;

import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * Resource missing <em>or</em> owned by another tenant. Both cases return 404 so callers cannot
 * probe for other schools' IDs.
 */
public class NotFoundException extends ApiException {

	public NotFoundException(String resource, Object id) {
		super(HttpStatus.NOT_FOUND, "not-found", resource + " not found", Map.of("resource", resource, "id", String.valueOf(id)));
	}
}
