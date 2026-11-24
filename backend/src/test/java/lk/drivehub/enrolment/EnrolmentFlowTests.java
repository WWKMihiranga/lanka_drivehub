package lk.drivehub.enrolment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@ApiTest
class EnrolmentFlowTests {

	static final String LDA = Api.id("sch-01").toString();
	static final String CAR_AUTO = Api.id("pkg-01-2").toString(); // Rs 44,000, deposit 30 % = 13,000 (rounded to 500)

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	String onlineBody(String name, LocalDate dob, String nic, String guardianName, String guardianPhone) {
		return """
				{"schoolSlug":"lanka-drive-academy","packageId":"%s","name":"%s","nic":"%s","dob":"%s","language":"si",
				 "instructorPreference":"female","town":"Maharagama","guardianName":%s,"guardianPhone":%s,"consent":true}"""
			.formatted(CAR_AUTO, name, nic, dob, guardianName == null ? "null" : "\"" + guardianName + "\"",
					guardianPhone == null ? "null" : "\"" + guardianPhone + "\"");
	}

	@Test
	void onlineEnrolmentIsPendingUntilTheDepositIsPaid() throws Exception {
		var s = api.signInFresh("077 666 0201");
		var created = mvc.perform(s.auth(post("/api/v1/me/enrolments")).contentType(MediaType.APPLICATION_JSON)
				.content(onlineBody("Ishan Wijesinghe", LocalDate.now().minusYears(25), "200112345678", null, null)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.deposit").value(13000))
			.andExpect(jsonPath("$.payment.amount").value(13000))
			.andExpect(jsonPath("$.payment.checkout.mode").value("local"))
			.andReturn();
		String enrolmentId = Api.read(created, "$.enrolmentId");
		String paymentId = Api.read(created, "$.payment.paymentId");
		assertThat(enrolmentStatus(enrolmentId)).isEqualTo("pending");

		// The access token from before enrolling has no student grant yet: refresh to pick it up.
		var refreshed = Api.session(mvc.perform(post("/api/v1/auth/refresh").cookie(s.refresh())).andExpect(status().isOk()).andReturn());
		mvc.perform(refreshed.auth(post("/api/v1/me/payments/" + paymentId + "/complete-local")).contentType(MediaType.APPLICATION_JSON)
				.content(Api.json("method", "lankaqr")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.ref").exists());
		assertThat(enrolmentStatus(enrolmentId)).isEqualTo("active");

		var portal = mvc.perform(refreshed.auth(get("/api/v1/me/portal"))).andExpect(status().isOk()).andReturn();
		assertThat((List<?>) Api.read(portal, "$.enrolments")).hasSize(1);
		assertThat((Integer) Api.read(portal, "$.enrolments[0].paid")).isEqualTo(13000);
		assertThat((String) Api.read(portal, "$.students[0].nic")).isEqualTo("2001123••••8");
		// Instructor preference "female" picked Chandani (first female B instructor) over Sunil.
		assertThat((String) Api.read(portal, "$.enrolments[0].instructorId")).isEqualTo(Api.id("ins-02").toString());
		List<Map<String, Object>> rows = Api.read(portal, "$.payments");
		assertThat(rows).extracting(r -> r.get("label") + ":" + r.get("status")).containsExactly("Deposit:paid", "Balance:due");
		// The NIC is stored encrypted, never in clear.
		Integer clear = jdbc.queryForObject("SELECT COUNT(*) FROM student WHERE CAST(nic_encrypted AS CHAR) LIKE '%200112345678%'",
				Integer.class);
		assertThat(clear).isZero();
	}

	@Test
	void underEighteensNeedAGuardianAndUnderSeventeensCantEnrol() throws Exception {
		var s = api.signInFresh("077 666 0202");
		mvc.perform(s.auth(post("/api/v1/me/enrolments")).contentType(MediaType.APPLICATION_JSON)
				.content(onlineBody("Teen Learner", LocalDate.now().minusYears(17).minusDays(3), "200912345678", null, null)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.parameter").value("guardianName"));
		mvc.perform(s.auth(post("/api/v1/me/enrolments")).contentType(MediaType.APPLICATION_JSON)
				.content(onlineBody("Young Learner", LocalDate.now().minusYears(16), "201012345678", "Parent Name", "077 412 9930")))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.code").value("too-young"));
	}

	@Test
	void walkInEnrolmentIsActiveWithTheDepositPaidAtTheDesk() throws Exception {
		var owner = api.signIn(Api.OWNER);
		var r = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments")).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"Ruwani Desk","phone":"077 666 0203","packageId":"%s","deposit":10000,"method":"cash"}""".formatted(CAR_AUTO)))
			.andExpect(status().isCreated())
			.andReturn();
		String enrolmentId = Api.read(r, "$.enrolmentId");
		assertThat(enrolmentStatus(enrolmentId)).isEqualTo("active");
		Integer invites = jdbc.queryForObject(
				"SELECT COUNT(*) FROM notification_outbox WHERE phone = '+94776660203' AND template_key = 'enrolment.invite'", Integer.class);
		assertThat(invites).isEqualTo(1);

		// Desk payment: 5,000 goes to the balance; paying more than is owed is refused.
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + enrolmentId + "/payments"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"amount\":5000,\"method\":\"bank\"}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.ref").exists());
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + enrolmentId + "/payments"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"amount\":50000,\"method\":\"cash\"}"))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.code").value("amount-over-balance"))
			.andExpect(jsonPath("$.balance").value(29000));
	}

	@Test
	void stagesMoveOneStepAtATime() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String e = Api.id("enr-09").toString(); // Chamodi, stage medical
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + e + "/stage")).contentType(MediaType.APPLICATION_JSON)
				.content(Api.json("to", "training")))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.code").value("stage-out-of-order"));
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + e + "/stage")).contentType(MediaType.APPLICATION_JSON)
				.content(Api.json("to", "written")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.stage").value("written"));
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + e + "/stage")).contentType(MediaType.APPLICATION_JSON)
				.content(Api.json("to", "permit")))
			.andExpect(jsonPath("$.stage").value("permit"))
			.andExpect(jsonPath("$.writtenResult").value("pass"))
			.andExpect(jsonPath("$.writtenAttempts").value(1))
			.andExpect(jsonPath("$.permitDate").exists());
		Integer audit = jdbc.queryForObject("SELECT COUNT(*) FROM stage_transition WHERE enrolment_id = ?", Integer.class,
				UuidBytes.of(Api.id("enr-09")));
		assertThat(audit).isEqualTo(2);
	}

	@Test
	void theMonthlyIntakeCapStopsNewEnrolments() throws Exception {
		// Southern Star: a school-specific cap of its current intake.
		String school = Api.id("sch-07").toString();
		jdbc.update("""
				INSERT INTO licence_rule (id, rule_key, rule_value, school_id, effective_from, created_at, updated_at)
				VALUES (UUID_TO_BIN(UUID()), 'noviceMonthlyCap', 0, ?, '2020-01-01', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
				UuidBytes.of(Api.id("sch-07")));
		try {
			var s = api.signInFresh("077 666 0204");
			mvc.perform(s.auth(post("/api/v1/me/enrolments")).contentType(MediaType.APPLICATION_JSON).content("""
					{"schoolSlug":"southern-star-drive-school","packageId":"%s","name":"Capped Learner","nic":"199912345678","dob":"1999-01-01",
					 "consent":true}""".formatted(Api.id("pkg-07-1"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("intake-cap-reached"));
		}
		finally {
			jdbc.update("DELETE FROM licence_rule WHERE school_id = ?", UuidBytes.of(Api.id("sch-07")));
		}
		assertThat(school).isNotBlank();
	}

	@Test
	void staffCanOnlyEnrolAtTheirOwnSchool() throws Exception {
		var owner = api.signIn(Api.OWNER);
		mvc.perform(owner.auth(post("/api/v1/schools/" + Api.id("sch-02") + "/enrolments")).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"Wrong School","phone":"077 666 0205","packageId":"%s","deposit":0}""".formatted(Api.id("pkg-02-1"))))
			.andExpect(status().isForbidden());
	}

	@Test
	void studentsSeeOnlyTheirOwnPayments() throws Exception {
		var dilini = api.signIn("072 564 8768");
		var portal = mvc.perform(dilini.auth(get("/api/v1/me/portal"))).andExpect(status().isOk()).andReturn();
		List<String> studentIds = Api.read(portal, "$.payments[*].studentId");
		assertThat(studentIds).isNotEmpty().containsOnly(Api.id("stu-01").toString());
		mvc.perform(dilini.auth(get("/api/v1/me/portal"))).andExpect(jsonPath("$.enrolments", hasSize(2)))
			.andExpect(jsonPath("$.schools[*].name", hasItem("Green Lane Driving School")));
	}

	private String enrolmentStatus(String enrolmentId) {
		return jdbc.queryForObject("SELECT status FROM enrolment WHERE id = UUID_TO_BIN(?)", String.class, enrolmentId);
	}

	static String path(String body, String p) {
		return JsonPath.read(body, p);
	}
}
