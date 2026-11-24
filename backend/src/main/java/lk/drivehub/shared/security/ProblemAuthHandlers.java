package lk.drivehub.shared.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lk.drivehub.shared.web.RequestIdFilter;

import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/** 401 / 403 in the same problem-detail format as every other API error. */
@Component
class ProblemAuthHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

	@Override
	public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e) throws IOException {
		write(response, 401, "unauthenticated", "Sign in to continue.");
	}

	@Override
	public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e) throws IOException {
		write(response, 403, "forbidden", "You don't have access to this.");
	}

	private static void write(HttpServletResponse response, int status, String code, String detail) throws IOException {
		response.setStatus(status);
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		String requestId = MDC.get(RequestIdFilter.MDC_KEY);
		response.getWriter().write("{\"type\":\"https://api.drivehub.lk/problems/" + code + "\",\"title\":\""
				+ (status == 401 ? "Unauthorized" : "Forbidden") + "\",\"status\":" + status + ",\"detail\":\"" + detail
				+ "\",\"code\":\"" + code + "\",\"requestId\":" + (requestId == null ? "null" : "\"" + requestId + "\"") + "}");
	}
}
