package lk.drivehub.shared.error;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lk.drivehub.shared.web.RequestIdFilter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * One error format for the whole API: RFC 7807 {@code application/problem+json}, always with
 * {@code code} and {@code requestId}. Validation errors add {@code errors: [{field, message}]}.
 */
@RestControllerAdvice
class ProblemHandler extends ResponseEntityExceptionHandler {

	static final String TYPE_BASE = "https://api.drivehub.lk/problems/";
	private static final Logger log = LoggerFactory.getLogger(ProblemHandler.class);

	@ExceptionHandler(ApiException.class)
	ProblemDetail handleApi(ApiException ex) {
		ProblemDetail pd = problem(ex.status(), ex.code(), ex.getMessage());
		ex.properties().forEach(pd::setProperty);
		return pd;
	}

	@ExceptionHandler(OptimisticLockingFailureException.class)
	ProblemDetail handleStale(OptimisticLockingFailureException ex) {
		return problem(HttpStatus.CONFLICT, "stale-version", "Someone else changed this record. Reload and try again.");
	}

	/**
	 * Safety net only: services should check rules first and throw a specific {@link ApiException}.
	 * Reaching this means a database constraint caught something the service missed.
	 */
	@ExceptionHandler(DataIntegrityViolationException.class)
	ProblemDetail handleIntegrity(DataIntegrityViolationException ex) {
		log.warn("Database constraint rejected a write", ex);
		return problem(HttpStatus.CONFLICT, "integrity-violation", "This change conflicts with existing data.");
	}

	@ExceptionHandler(Exception.class)
	ProblemDetail handleUnexpected(Exception ex) {
		log.error("Unhandled error", ex);
		return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Something went wrong on our side.");
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "validation-failed", "Some fields are invalid.");
		List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream().map(fe -> {
			Map<String, String> m = new LinkedHashMap<>();
			m.put("field", fe.getField());
			m.put("message", fe.getDefaultMessage());
			return m;
		}).toList();
		pd.setProperty("errors", errors);
		return ResponseEntity.badRequest().body(pd);
	}

	/** Adds {@code code} and {@code requestId} to Spring MVC's built-in problem responses too. */
	@Override
	protected ResponseEntity<Object> createResponseEntity(Object body, HttpHeaders headers, HttpStatusCode statusCode,
			WebRequest request) {
		if (body instanceof ProblemDetail pd && (pd.getProperties() == null || !pd.getProperties().containsKey("code"))) {
			String code = HttpStatus.resolve(statusCode.value()) != null
					? HttpStatus.valueOf(statusCode.value()).name().toLowerCase().replace('_', '-') : "error";
			pd.setType(URI.create(TYPE_BASE + code));
			pd.setProperty("code", code);
			pd.setProperty("requestId", MDC.get(RequestIdFilter.MDC_KEY));
		}
		return super.createResponseEntity(body, headers, statusCode, request);
	}

	static ProblemDetail problem(HttpStatus status, String code, String detail) {
		ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
		pd.setType(URI.create(TYPE_BASE + code));
		pd.setTitle(status.getReasonPhrase());
		pd.setProperty("code", code);
		pd.setProperty("requestId", MDC.get(RequestIdFilter.MDC_KEY));
		return pd;
	}
}
