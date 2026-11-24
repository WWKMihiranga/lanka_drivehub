package lk.drivehub.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@ApiTest
class AuthFlowTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void otpSignInIssuesAccessTokenAndHttpOnlyRefreshCookie() throws Exception {
		var s = api.signInFresh(Api.OWNER);
		assertThat(s.refresh()).isNotNull();
		assertThat(s.refresh().isHttpOnly()).isTrue();
		assertThat(s.refresh().getPath()).isEqualTo("/api/v1/auth");
		mvc.perform(s.auth(get("/api/v1/auth/me")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Pradeep Rodrigo"))
			.andExpect(jsonPath("$.phone").value("077 100 0001"))
			.andExpect(jsonPath("$.grants[0].role").value("SCHOOL_OWNER"))
			.andExpect(jsonPath("$.grants[0].schoolId").value(Api.id("sch-01").toString()));
	}

	@Test
	void smsIsSentThroughTheLogGatewayWithoutTheCodeStoredInClear() throws Exception {
		api.signInFresh(Api.FRONT_DESK);
		Integer sent = jdbc.queryForObject(
				"SELECT COUNT(*) FROM notification_outbox WHERE phone = '+94771000003' AND template_key = 'auth.otp'", Integer.class);
		assertThat(sent).isPositive();
		Integer clear = jdbc.queryForObject("SELECT COUNT(*) FROM otp_challenge WHERE code_hash = '246810'", Integer.class);
		assertThat(clear).isZero();
	}

	@Test
	void refreshRotatesAndAReusedRefreshTokenEndsTheWholeSession() throws Exception {
		var first = api.signInFresh("077 555 0101");
		var r1 = mvc.perform(post("/api/v1/auth/refresh").cookie(first.refresh())).andExpect(status().isOk()).andReturn();
		var second = Api.session(r1);
		assertThat(second.refresh().getValue()).isNotEqualTo(first.refresh().getValue());

		// Replaying the old (rotated) cookie looks like theft: 401, and the new one dies too.
		mvc.perform(post("/api/v1/auth/refresh").cookie(first.refresh())).andExpect(status().isUnauthorized())
			.andExpect(cookie().maxAge("dh_refresh", 0));
		mvc.perform(post("/api/v1/auth/refresh").cookie(second.refresh())).andExpect(status().isUnauthorized());
	}

	@Test
	void logoutRevokesTheRefreshToken() throws Exception {
		var s = api.signInFresh("077 555 0102");
		mvc.perform(post("/api/v1/auth/logout").cookie(s.refresh())).andExpect(status().isNoContent())
			.andExpect(cookie().maxAge("dh_refresh", 0));
		mvc.perform(post("/api/v1/auth/refresh").cookie(s.refresh())).andExpect(status().isUnauthorized());
	}

	@Test
	void wrongCodesAreRejectedAndCounted() throws Exception {
		String phone = "077 555 0103";
		mvc.perform(post("/api/v1/auth/otp/request").contentType(MediaType.APPLICATION_JSON).content(Api.json("phone", phone)))
			.andExpect(status().isAccepted());
		for (int i = 0; i < 5; i++) {
			mvc.perform(post("/api/v1/auth/otp/verify").contentType(MediaType.APPLICATION_JSON)
					.content("{\"phone\":\"" + phone + "\",\"code\":\"000000\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("otp-invalid"));
		}
		// Attempts used up: even the right code no longer works.
		mvc.perform(post("/api/v1/auth/otp/verify").contentType(MediaType.APPLICATION_JSON)
				.content("{\"phone\":\"" + phone + "\",\"code\":\"" + Api.CODE + "\"}"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("otp-expired"));
	}

	@Test
	void codeRequestsAreRateLimitedPerPhone() throws Exception {
		String body = Api.json("phone", "077 555 0104");
		for (int i = 0; i < 3; i++) {
			mvc.perform(post("/api/v1/auth/otp/request").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isAccepted());
		}
		mvc.perform(post("/api/v1/auth/otp/request").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.code").value("otp-rate-limited"));
	}

	@Test
	void rejectsNumbersThatAreNotSriLankanMobiles() throws Exception {
		mvc.perform(post("/api/v1/auth/otp/request").contentType(MediaType.APPLICATION_JSON).content(Api.json("phone", "011 285 4412")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.parameter").value("phone"));
	}

	@Test
	void adminSignsInWithPassword() throws Exception {
		var s = api.admin();
		mvc.perform(s.auth(get("/api/v1/auth/me"))).andExpect(jsonPath("$.grants[*].role", hasItem("PLATFORM_ADMIN")));
		mvc.perform(post("/api/v1/auth/password").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"admin@drivehub.lk\",\"password\":\"wrong\"}"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("bad-credentials"));
	}

	@Test
	void aSeededStudentClaimsTheirProfileOnFirstSignIn() throws Exception {
		// Kasun (stu-02) was enrolled at the desk and has no account yet.
		String kasun = jdbc.queryForObject("SELECT phone FROM student WHERE id = ?", String.class,
				lk.drivehub.shared.persistence.UuidBytes.of(Api.id("stu-02")));
		var s = api.signInFresh(kasun);
		mvc.perform(s.auth(get("/api/v1/auth/me")))
			.andExpect(jsonPath("$.name").value("Kasun Jayasinghe"))
			.andExpect(jsonPath("$.grants[0].role").value("STUDENT"))
			.andExpect(jsonPath("$.grants[0].studentId").value(Api.id("stu-02").toString()));
	}

	@Test
	void demoAccountsAreHiddenUnlessEnabled() throws Exception {
		mvc.perform(get("/api/v1/auth/demo-accounts")).andExpect(status().isNotFound());
	}
}
