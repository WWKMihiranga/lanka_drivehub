package lk.drivehub.learners;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lk.drivehub.shared.jobs.ScheduledJob;
import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Phase 9: per-school sharing is enforced in school views, data export, and account deletion. */
@ApiTest
class PrivacyTests {

	static final String DILINI = "072 564 8768";
	static final String LDA = Api.id("sch-01").toString();
	static final String STU = Api.id("stu-01").toString();

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	List<ScheduledJob> jobs;

	@Test
	void withdrawingConsentHidesTheStudentsDetailsFromThatSchool() throws Exception {
		var dilini = api.signIn(DILINI);
		var desk = api.signIn(Api.FRONT_DESK);
		String student = "$.students[?(@.id == '" + STU + "')]";
		try {
			mvc.perform(dilini.auth(put("/api/v1/me/consents/" + LDA)).contentType(MediaType.APPLICATION_JSON).content("{\"share\":false}"))
				.andExpect(status().isOk());
			mvc.perform(dilini.auth(get("/api/v1/me/portal"))).andExpect(jsonPath("$.privacy.sharing['" + LDA + "']").value(false));
			mvc.perform(desk.auth(get("/api/v1/schools/" + LDA + "/portal")))
				.andExpect(jsonPath(student + ".name").value("Dilini Fernando"))
				.andExpect(jsonPath(student + ".phone").value("Not shared"))
				.andExpect(jsonPath(student + ".nic").value("Not shared"));
			mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + Api.id("enr-01") + "/reminder")))
				.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("not-shared"));
		}
		finally {
			mvc.perform(dilini.auth(put("/api/v1/me/consents/" + LDA)).contentType(MediaType.APPLICATION_JSON).content("{\"share\":true}"))
				.andExpect(status().isOk());
		}
		mvc.perform(desk.auth(get("/api/v1/schools/" + LDA + "/portal"))).andExpect(jsonPath(student + ".phone").value("072 564 8768"));
		Integer history = jdbc.queryForObject("SELECT COUNT(*) FROM consent WHERE student_id = ? AND school_id = ?", Integer.class,
				UuidBytes.of(Api.id("stu-01")), UuidBytes.of(Api.id("sch-01")));
		assertThat(history).isGreaterThanOrEqualTo(2); // the withdrawn period stays on record
		mvc.perform(dilini.auth(put("/api/v1/me/consents/" + Api.id("sch-05"))).contentType(MediaType.APPLICATION_JSON).content("{\"share\":true}"))
			.andExpect(status().isNotFound());
	}

	@Test
	void studentsDownloadEverythingHeldAboutThem() throws Exception {
		mvc.perform(api.signIn(Api.OWNER).auth(post("/api/v1/schools/" + LDA + "/enrolments")).contentType(MediaType.APPLICATION_JSON).content("""
				{"name":"Export Me","phone":"077 000 0302","nic":"200066601234","packageId":"%s","deposit":5000,"method":"cash"}"""
			.formatted(Api.id("pkg-01-1")))).andExpect(status().isCreated());
		var me = api.signInFresh("077 000 0302");
		mvc.perform(me.auth(get("/api/v1/me/data-export")))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Disposition", containsString("attachment; filename=\"drivehub-my-data-")))
			.andExpect(jsonPath("$.profile.name").value("Export Me"))
			.andExpect(jsonPath("$.profile.nic").value("200066601234")) // in full: it is the student's own data
			.andExpect(jsonPath("$.enrolments[0].id").exists())
			.andExpect(jsonPath("$.payments[0].amount").value(5000))
			.andExpect(jsonPath("$.reminders.sms").value(true));
		Integer logged = jdbc.queryForObject("""
				SELECT COUNT(*) FROM data_request r JOIN student s ON s.id = r.student_id
				WHERE s.phone = '+94770000302' AND r.request_type = 'export' AND r.status = 'completed'""", Integer.class);
		assertThat(logged).isEqualTo(1);
		mvc.perform(api.signIn(Api.OWNER).auth(get("/api/v1/me/data-export"))).andExpect(status().isForbidden());
	}

	@Test
	void deletingAnAccountErasesTheDetailsAfterTheGracePeriodButKeepsSchoolRecords() throws Exception {
		var owner = api.signIn(Api.OWNER);
		var created = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments")).contentType(MediaType.APPLICATION_JSON).content("""
				{"name":"Delete Me","phone":"077 000 0301","nic":"200055501234","packageId":"%s","deposit":5000,"method":"cash"}"""
			.formatted(Api.id("pkg-01-1")))).andExpect(status().isCreated()).andReturn();
		String studentId = Api.read(created, "$.studentId");
		String enrolmentId = Api.read(created, "$.enrolmentId");
		var me = api.signInFresh("077 000 0301"); // claims the walk-in profile

		var first = mvc.perform(me.auth(post("/api/v1/me/data-requests")).contentType(MediaType.APPLICATION_JSON).content(Api.json("type", "delete")))
			.andExpect(status().isAccepted()).andReturn();
		var again = mvc.perform(me.auth(post("/api/v1/me/data-requests")).contentType(MediaType.APPLICATION_JSON).content(Api.json("type", "delete")))
			.andExpect(status().isAccepted()).andReturn();
		assertThat((String) Api.read(again, "$.dueAt")).isEqualTo(Api.read(first, "$.dueAt"));

		ScheduledJob deletion = jobs.stream().filter(j -> j.name().equals("account-deletion")).findFirst().orElseThrow();
		assertThat(deletion.run(Instant.now())).isZero(); // still in the grace period
		assertThat(deletion.run(Instant.now().plus(Duration.ofDays(8)))).isEqualTo(1);

		byte[] sid = UuidBytes.of(UUID.fromString(studentId));
		assertThat(jdbc.queryForObject("SELECT name FROM student WHERE id = ?", String.class, sid)).isEqualTo("Deleted student");
		assertThat(jdbc.queryForObject("SELECT nic_encrypted IS NULL AND anonymised_at IS NOT NULL FROM student WHERE id = ?", Boolean.class, sid))
			.isTrue();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_account WHERE phone = '+94770000301'", Integer.class)).isZero();
		mvc.perform(post("/api/v1/auth/refresh").cookie(me.refresh())).andExpect(status().isUnauthorized());
		// The school keeps the enrolment and its payments, now pointing at an anonymous student.
		mvc.perform(owner.auth(get("/api/v1/schools/" + LDA + "/portal")))
			.andExpect(jsonPath("$.enrolments[?(@.id == '" + enrolmentId + "')]").exists())
			.andExpect(jsonPath("$.students[?(@.id == '" + studentId + "')].name").value("Deleted student"));
		Integer sms = jdbc.queryForObject("""
				SELECT COUNT(*) FROM notification_outbox WHERE phone = '+94770000301' AND template_key IN ('privacy.delete-received', 'privacy.deleted')""",
				Integer.class);
		assertThat(sms).isEqualTo(2);
		// The number can sign up again as a new person.
		api.signInFresh("077 000 0301");
	}
}
