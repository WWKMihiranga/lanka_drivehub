package lk.drivehub.shared.web;

import java.io.IOException;
import java.time.Clock;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lk.drivehub.shared.config.DriveHubProperties;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Fixed one-minute windows per (rule, client IP), kept in memory. Good enough for one instance;
 * with several instances each enforces its own share (move the counters to Redis then).
 * Over the limit the API answers 429 {@code rate-limited} with {@code Retry-After}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

	private static final long WINDOW_MS = 60_000;
	private static final int MAX_KEYS = 50_000;

	private final RateLimitProperties props;
	private final String base;
	private final Clock clock;
	private final Map<String, Window> windows = new ConcurrentHashMap<>();

	private record Window(long start, AtomicInteger count) {
	}

	public RateLimitFilter(RateLimitProperties props, DriveHubProperties app, Clock clock) {
		this.props = props;
		this.base = app.api().basePath();
		this.clock = clock;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !props.enabled() || "OPTIONS".equals(request.getMethod()) || !request.getRequestURI().startsWith(base + "/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String path = request.getRequestURI().substring(base.length());
		boolean write = !"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod());
		String rule;
		int limit;
		if (path.startsWith("/auth/") && write) {
			rule = "auth";
			limit = props.authPerMinute();
		}
		else if (path.startsWith("/public/") && write) {
			rule = "public";
			limit = props.publicWritesPerMinute();
		}
		else {
			rule = "api";
			limit = props.apiPerMinute();
		}
		long now = clock.millis();
		long retryAfter = hit(rule + "|" + clientIp(request), limit, now);
		if (retryAfter > 0) {
			tooMany(response, retryAfter);
			return;
		}
		chain.doFilter(request, response);
	}

	/** Counts one request; returns 0 if allowed, else the seconds until the window resets. */
	long hit(String key, int limit, long now) {
		long start = now - now % WINDOW_MS;
		if (windows.size() > MAX_KEYS) {
			evictBefore(start);
		}
		Window w = windows.compute(key, (k, old) -> old == null || old.start() != start ? new Window(start, new AtomicInteger()) : old);
		if (w.count().incrementAndGet() <= limit) {
			return 0;
		}
		return Math.max(1, (start + WINDOW_MS - now + 999) / 1000);
	}

	private void evictBefore(long start) {
		for (Iterator<Window> it = windows.values().iterator(); it.hasNext();) {
			if (it.next().start() < start) {
				it.remove();
			}
		}
	}

	private String clientIp(HttpServletRequest request) {
		if (props.trustForwardedFor()) {
			String fwd = request.getHeader("X-Forwarded-For");
			if (fwd != null && !fwd.isBlank()) {
				return fwd.split(",")[0].strip();
			}
		}
		return request.getRemoteAddr();
	}

	private static void tooMany(HttpServletResponse response, long retryAfter) throws IOException {
		response.setStatus(429);
		response.setHeader("Retry-After", String.valueOf(retryAfter));
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		String requestId = MDC.get(RequestIdFilter.MDC_KEY);
		response.getWriter().write("""
				{"type":"https://api.drivehub.lk/problems/rate-limited","title":"Too Many Requests","status":429,\
				"detail":"Too many requests. Wait a moment and try again.","code":"rate-limited","retryAfterSeconds":%d,"requestId":"%s"}"""
			.formatted(retryAfter, requestId == null ? "" : requestId));
	}
}
