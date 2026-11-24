package lk.drivehub.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Student details, a student's own profile, guardians' read-only sign-in and learners' reviews. */
@ApiTest
class LearnerAccountTests {

	static final String LDA = Api.id("sch-01").toString();
	static final byte[] LDA_BIN = UuidBytes.of(Api.id("sch-01"));

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	private String walkIn(String name, String phone) throws Exception {
		var r = mvc.perform(api.signIn(Api.OWNER).auth(post("/api/v1/schools/" + LDA + "/enrolments")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"%s\",\"phone\":\"%s\",\"packageId\":\"%s\",\"deposit\":20000,\"method\":\"cash\"}".formatted(name, phone,
						Api.id("pkg-01-1"))))
			.andExpect(status().isCreated()).andReturn();
		return Api.read(r, "$.studentId");
	}

	@Test
	void theOfficeCorrectsDetailsAndAddsAGuardianWhoCanFollowProgress() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String student = walkIn("Kasuni Perrera", "077 666 1001");
		mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/students/" + student)).contentType(MediaType.APPLICATION_JSON).content("""
				{"name":"Kasuni Perera","nic":"200512345678","dob":"2005-03-04","phone":"077 666 1002",
				 "guardianName":"Sunil Perera","guardianPhone":"077 666 1003","guardianRelation":"Father"}"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Kasuni Perera"))
			.andExpect(jsonPath("$.guardian.relation").value("Father"));
		mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/students/" + student)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"nic\":\"12\"}"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.parameter").value("nic"));

		var father = api.signInFresh("077 666 1003");
		mvc.perform(father.auth(get("/api/v1/me/portal")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.students[0].name").value("Kasuni Perera"));
		// Read-only: a guardian can't book.
		mvc.perform(father.auth(post("/api/v1/me/lessons")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"enrolmentId\":\"" + UUID.randomUUID() + "\",\"start\":\"2030-01-01T04:30:00Z\"}"))
			.andExpect(status().isForbidden());

		// Once the student signs in with the number, only they can change it.
		api.signInFresh("077 666 1002");
		mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/students/" + student)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"phone\":\"077 666 1004\"}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("phone-linked"));
	}

	@Test
	void anotherSchoolCantEditAStudentWhoStoppedSharing() throws Exception {
		var dilini = api.signIn("072 564 8768");
		String id = jdbc.queryForObject("SELECT HEX(student_id) FROM enrolment WHERE id = ?", String.class, UuidBytes.of(Api.id("enr-01")));
		String studentId = UuidBytes.from(java.util.HexFormat.of().parseHex(id)).toString();
		try {
			mvc.perform(dilini.auth(put("/api/v1/me/consents/" + LDA)).contentType(MediaType.APPLICATION_JSON).content("{\"share\":false}"))
				.andExpect(status().is2xxSuccessful());
			mvc.perform(api.signIn(Api.OWNER).auth(put("/api/v1/schools/" + LDA + "/students/" + studentId)).contentType(MediaType.APPLICATION_JSON)
					.content("{\"town\":\"Nugegoda\"}"))
				.andExpect(status().isForbidden());
		}
		finally {
			mvc.perform(dilini.auth(put("/api/v1/me/consents/" + LDA)).contentType(MediaType.APPLICATION_JSON).content("{\"share\":true}"))
				.andExpect(status().is2xxSuccessful());
		}
	}

	@Test
	void aStudentChangesTheirOwnLanguageForTheAppAndSms() throws Exception {
		walkIn("Language Test", "077 666 1011");
		var me = api.signInFresh("077 666 1011");
		mvc.perform(me.auth(patch("/api/v1/me/profile")).contentType(MediaType.APPLICATION_JSON).content("{\"language\":\"ta\",\"town\":\"Jaffna\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.language").value("ta")).andExpect(jsonPath("$.town").value("Jaffna"));
		String locale = jdbc.queryForObject("SELECT locale FROM user_account WHERE phone = '+94776661011'", String.class);
		assertThat(locale).isEqualTo("ta");
	}

	@Test
	void aLearnerReviewsTheirSchoolOnceAfterALesson() throws Exception {
		var dilini = api.signIn("072 564 8768");
		String enrolment = Api.id("enr-01").toString();
		BigDecimal before = jdbc.queryForObject("SELECT rating FROM school WHERE id = ?", BigDecimal.class, LDA_BIN);
		Integer count = jdbc.queryForObject("SELECT review_count FROM school WHERE id = ?", Integer.class, LDA_BIN);
		try {
			mvc.perform(dilini.auth(post("/api/v1/me/enrolments/" + enrolment + "/review")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"rating\":5,\"text\":\"Patient instructors and easy booking.\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.author").value("Dilini F."));
			Integer after = jdbc.queryForObject("SELECT review_count FROM school WHERE id = ?", Integer.class, LDA_BIN);
			assertThat(after).isEqualTo(count + 1);
			mvc.perform(get("/api/v1/public/schools/lanka-drive-academy/reviews"))
				.andExpect(jsonPath("$[*].text", hasItem("Patient instructors and easy booking.")));
			mvc.perform(dilini.auth(post("/api/v1/me/enrolments/" + enrolment + "/review")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"rating\":4,\"text\":\"Trying to review twice.\"}"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("already-reviewed"));
			mvc.perform(dilini.auth(get("/api/v1/me/portal"))).andExpect(jsonPath("$.reviews[*].enrolmentId", hasItem(enrolment)));
		}
		finally {
			jdbc.update("DELETE FROM review WHERE enrolment_id = ?", UuidBytes.of(Api.id("enr-01")));
			jdbc.update("UPDATE school SET rating = ?, review_count = ? WHERE id = ?", before, count, LDA_BIN);
		}
	}
}
