package lk.drivehub.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.util.List;

import lk.drivehub.shared.config.DriveHubProperties;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTests {

	final Clock clock = Clock.fixed(Instant.parse("2026-11-17T10:00:10Z"), ZoneOffset.UTC);
	final RateLimitFilter filter = new RateLimitFilter(new RateLimitProperties(true, 3, 2, 100, false),
			new DriveHubProperties(ZoneId.of("Asia/Colombo"), new DriveHubProperties.Api("/api/v1"), new DriveHubProperties.Cors(List.of())), clock);

	@Test
	void signInAttemptsAreLimitedPerAddressWithRetryAfter() throws Exception {
		for (int i = 0; i < 3; i++) {
			assertThat(call("POST", "/api/v1/auth/otp/request", "10.0.0.1").getStatus()).isEqualTo(200);
		}
		MockHttpServletResponse blocked = call("POST", "/api/v1/auth/otp/request", "10.0.0.1");
		assertThat(blocked.getStatus()).isEqualTo(429);
		assertThat(blocked.getHeader("Retry-After")).isEqualTo("50");
		assertThat(blocked.getContentAsString()).contains("\"code\":\"rate-limited\"");
		// Another address, and reads, are not affected.
		assertThat(call("POST", "/api/v1/auth/otp/request", "10.0.0.2").getStatus()).isEqualTo(200);
		assertThat(call("GET", "/api/v1/auth/me", "10.0.0.1").getStatus()).isEqualTo(200);
	}

	@Test
	void publicFormsHaveTheirOwnTighterLimit() throws Exception {
		assertThat(call("POST", "/api/v1/public/leads", "10.0.0.9").getStatus()).isEqualTo(200);
		assertThat(call("POST", "/api/v1/public/leads", "10.0.0.9").getStatus()).isEqualTo(200);
		assertThat(call("POST", "/api/v1/public/leads", "10.0.0.9").getStatus()).isEqualTo(429);
		assertThat(call("GET", "/api/v1/public/schools", "10.0.0.9").getStatus()).isEqualTo(200);
	}

	@Test
	void theWindowResetsEachMinute() {
		long t = Instant.parse("2026-11-17T10:00:00Z").toEpochMilli();
		assertThat(filter.hit("k", 1, t)).isZero();
		assertThat(filter.hit("k", 1, t + 30_000)).isEqualTo(30);
		assertThat(filter.hit("k", 1, t + 60_000)).isZero();
	}

	private MockHttpServletResponse call(String method, String uri, String ip) throws Exception {
		MockHttpServletRequest req = new MockHttpServletRequest(method, uri);
		req.setRemoteAddr(ip);
		MockHttpServletResponse res = new MockHttpServletResponse();
		filter.doFilter(req, res, new MockFilterChain());
		return res;
	}
}
