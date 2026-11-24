package lk.drivehub.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Phase 7: plans, the licence rule library, the approval workflow and the admin overview figures. */
@ApiTest
class AdminPlatformTests {

	static final UUID PENDING = Api.id("sch-08");
	static final String PLANS = """
			[{"code":"starter","name":"Starter","price":4900,"students":60,"sms":300,"branches":1},
			 {"code":"growth","name":"Growth","price":%s,"students":250,"sms":1500,"branches":2},
			 {"code":"multi","name":"Multi-branch","price":19900,"students":0,"sms":6000,"branches":0}]""";

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void adminEditsPlansAndTheChangeIsAudited() throws Exception {
		var admin = api.admin();
		try {
			mvc.perform(admin.auth(put("/api/v1/admin/plans")).contentType(MediaType.APPLICATION_JSON).content(PLANS.formatted("10900")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[1].price").value(10900))
				.andExpect(jsonPath("$[2].students").value(0));
			mvc.perform(admin.auth(get("/api/v1/admin/portal"))).andExpect(jsonPath("$.plans[1].price").value(10900));
			assertThat(jdbc.queryForObject("SELECT max_students IS NULL FROM plan WHERE code = 'multi'", Boolean.class)).isTrue();
			mvc.perform(admin.auth(get("/api/v1/admin/audit"))).andExpect(jsonPath("$[0].action").value("plan.update"))
				.andExpect(jsonPath("$[0].actorName").value("Nadia (DriveHub)"));
			mvc.perform(admin.auth(put("/api/v1/admin/plans")).contentType(MediaType.APPLICATION_JSON).content(PLANS.formatted("-1")))
				.andExpect(status().isBadRequest());
		}
		finally {
			mvc.perform(admin.auth(put("/api/v1/admin/plans")).contentType(MediaType.APPLICATION_JSON).content(PLANS.formatted("9900")))
				.andExpect(status().isOk());
		}
	}

	@Test
	void onlyAdminsSeePlatformScreens() throws Exception {
		var owner = api.signIn(Api.OWNER);
		mvc.perform(owner.auth(get("/api/v1/admin/plans"))).andExpect(status().isForbidden());
		mvc.perform(owner.auth(put("/api/v1/admin/licence-rules")).contentType(MediaType.APPLICATION_JSON).content("{\"noviceMonthlyCap\":1}"))
			.andExpect(status().isForbidden());
		mvc.perform(owner.auth(get("/api/v1/admin/audit"))).andExpect(status().isForbidden());
	}

	@Test
	void ruleLibraryChangesApplyAtOnceAndKeepHistory() throws Exception {
		var admin = api.admin();
		var owner = api.signIn(Api.OWNER);
		try {
			mvc.perform(admin.auth(put("/api/v1/admin/licence-rules")).contentType(MediaType.APPLICATION_JSON).content("{\"noviceMonthlyCap\":1}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.noviceMonthlyCap").value(1));
			mvc.perform(owner.auth(get("/api/v1/schools/" + Api.id("sch-01") + "/portal"))).andExpect(jsonPath("$.licenceRules.noviceMonthlyCap").value(1));
			// Lanka Drive already enrolled more than one learner this month: the walk-in is refused by the new cap.
			mvc.perform(owner.auth(post("/api/v1/schools/" + Api.id("sch-01") + "/enrolments")).contentType(MediaType.APPLICATION_JSON).content("""
					{"name":"Capped Learner","phone":"077 000 0201","packageId":"%s","deposit":0,"method":"cash"}""".formatted(Api.id("pkg-01-1"))))
				.andExpect(status().isUnprocessableEntity());
			Integer rows = jdbc.queryForObject("SELECT COUNT(*) FROM licence_rule WHERE rule_key = 'noviceMonthlyCap' AND school_id IS NULL",
					Integer.class);
			assertThat(rows).isEqualTo(2); // the 2020 default is kept as history
			mvc.perform(admin.auth(put("/api/v1/admin/licence-rules")).contentType(MediaType.APPLICATION_JSON).content("{\"minAgeTrial\":12}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.parameter").value("minAgeTrial"));
		}
		finally {
			mvc.perform(admin.auth(put("/api/v1/admin/licence-rules")).contentType(MediaType.APPLICATION_JSON).content("{\"noviceMonthlyCap\":40}"))
				.andExpect(status().isOk());
		}
	}

	@Test
	void applicationsAreApprovedOrRejectedAndTheOwnerIsTold() throws Exception {
		var admin = api.admin();
		var since = java.sql.Timestamp.from(java.time.Instant.now().minusMillis(1));
		try {
			mvc.perform(admin.auth(post("/api/v1/admin/schools/" + PENDING + "/status")).contentType(MediaType.APPLICATION_JSON)
					.content(Api.json("status", "rejected"))).andExpect(status().isNoContent());
			mvc.perform(admin.auth(post("/api/v1/admin/schools/" + PENDING + "/status")).contentType(MediaType.APPLICATION_JSON)
					.content(Api.json("status", "suspended"))).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("invalid-transition"));
			mvc.perform(admin.auth(post("/api/v1/admin/schools/" + PENDING + "/status")).contentType(MediaType.APPLICATION_JSON)
					.content(Api.json("status", "active"))).andExpect(status().isNoContent());
			Integer told = jdbc.queryForObject("""
					SELECT COUNT(*) FROM notification_outbox
					WHERE school_id = ? AND phone = '+94771000008' AND template_key IN ('school.rejected', 'school.approved') AND created_at >= ?""",
					Integer.class, UuidBytes.of(PENDING), since);
			assertThat(told).isEqualTo(2);
			Integer audited = jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action = 'school.status' AND target_id = ? AND at >= ?",
					Integer.class, PENDING.toString(), since);
			assertThat(audited).isEqualTo(2);
			// Approved: the applicant can sign in to their school office.
			mvc.perform(api.signInFresh("077 100 0008").auth(get("/api/v1/schools/" + PENDING + "/portal"))).andExpect(status().isOk());
		}
		finally {
			jdbc.update("DELETE FROM membership WHERE school_id = ?", UuidBytes.of(PENDING));
			jdbc.update("UPDATE school SET status = 'pending', verified = FALSE, approved_at = NULL WHERE id = ?", UuidBytes.of(PENDING));
		}
	}

	@Test
	void overviewFiguresComeFromRealData() throws Exception {
		mvc.perform(api.admin().auth(get("/api/v1/admin/portal")))
			.andExpect(jsonPath("$.platform.growth", hasSize(6)))
			.andExpect(jsonPath("$.platform.growth[5].value").value(7))
			.andExpect(jsonPath("$.platform.growth[0].value").value(1))
			.andExpect(jsonPath("$.platform.liveDelta").value(17))
			.andExpect(jsonPath("$.platform.smsAllowance").value(300 * 3 + 1500 * 3 + 6000))
			.andExpect(jsonPath("$.licenceRules.maxWrittenAttempts").value(3))
			.andExpect(jsonPath("$.plans", hasSize(3)));
	}
}
