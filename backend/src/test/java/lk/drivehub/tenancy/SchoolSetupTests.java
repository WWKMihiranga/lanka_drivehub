package lk.drivehub.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Settings and Instructors pages: staff, branches, public profile and instructors, set up without the demo seed. Each test removes what it adds. */
@ApiTest
class SchoolSetupTests {

	static final String LDA = Api.id("sch-01").toString();
	static final byte[] LDA_BIN = UuidBytes.of(Api.id("sch-01"));

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void anAddedStaffMemberSignsInWithTheirPhoneAndLosesAccessWhenRemoved() throws Exception {
		var owner = api.signIn(Api.OWNER);
		try {
			var created = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/staff")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Tharindu Desk\",\"phone\":\"077 555 0711\",\"role\":\"front_desk\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.role").value("front_desk"))
				.andExpect(jsonPath("$.hasAccount").value(true))
				.andReturn();
			String id = Api.read(created, "$.id");
			var desk = api.signInFresh("077 555 0711");
			mvc.perform(desk.auth(get("/api/v1/auth/me"))).andExpect(jsonPath("$.grants[*].role", hasItem("FRONT_DESK")));
			mvc.perform(desk.auth(get("/api/v1/schools/" + LDA + "/portal"))).andExpect(status().isOk());
			mvc.perform(owner.auth(get("/api/v1/schools/" + LDA + "/portal"))).andExpect(jsonPath("$.staff[*].name", hasItem("Tharindu Desk")));

			mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/staff/" + id)).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Tharindu Perera\",\"role\":\"accountant\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.role").value("accountant"));
			mvc.perform(api.signInFresh("077 555 0711").auth(get("/api/v1/auth/me")))
				.andExpect(jsonPath("$.grants[*].role", hasItem("ACCOUNTANT")))
				.andExpect(jsonPath("$.grants[*].role", not(hasItem("FRONT_DESK"))));

			mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/staff")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Again\",\"phone\":\"0775550711\",\"role\":\"front_desk\"}"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("duplicate-staff"));

			mvc.perform(owner.auth(delete("/api/v1/schools/" + LDA + "/staff/" + id))).andExpect(status().isNoContent());
			mvc.perform(api.signInFresh("077 555 0711").auth(get("/api/v1/schools/" + LDA + "/portal"))).andExpect(status().isForbidden());
		}
		finally {
			jdbc.update("DELETE FROM membership WHERE school_id = ? AND user_id = (SELECT id FROM user_account WHERE phone = '+94775550711')", LDA_BIN);
			jdbc.update("DELETE FROM staff_member WHERE school_id = ? AND phone = '+94775550711'", LDA_BIN);
		}
	}

	@Test
	void theSchoolAlwaysKeepsAnOwnerAndOnlyOwnersManageStaff() throws Exception {
		String pradeep = UuidBytes.from(jdbc.queryForObject("SELECT id FROM staff_member WHERE school_id = ? AND role = 'owner'", byte[].class, LDA_BIN))
			.toString();
		mvc.perform(api.signIn(Api.OWNER).auth(delete("/api/v1/schools/" + LDA + "/staff/" + pradeep)))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("last-owner"));
		mvc.perform(api.signIn(Api.FRONT_DESK).auth(post("/api/v1/schools/" + LDA + "/staff")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"X\",\"phone\":\"077 555 0712\",\"role\":\"owner\"}"))
			.andExpect(status().isForbidden());
	}

	@Test
	void branchesAreAddedWithAMapLocation() throws Exception {
		var owner = api.signIn(Api.OWNER);
		try {
			var created = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/branches")).contentType(MediaType.APPLICATION_JSON)
					.content("""
							{"name":"Maharagama","address":"12 High Level Road, Maharagama","town":"Maharagama","hours":"Mon–Sat 7 am – 6 pm",
							 "location":"6.8480, 79.9265"}"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.lat").value(6.848))
				.andReturn();
			String id = Api.read(created, "$.id");
			mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/branches/" + id)).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Maharagama town\",\"address\":\"14 High Level Road\",\"town\":\"Maharagama\",\"location\":\"6.85, 79.93\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Maharagama town"));
			mvc.perform(get("/api/v1/public/schools/lanka-drive-academy")).andExpect(jsonPath("$.branches[*].name", hasItem("Maharagama town")));
			mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/branches")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"London\",\"address\":\"1 Strand\",\"town\":\"London\",\"location\":\"51.5, -0.12\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.parameter").value("location"));
		}
		finally {
			jdbc.update("DELETE FROM branch WHERE school_id = ? AND town = 'Maharagama'", LDA_BIN);
		}
	}

	@Test
	void theOwnerEditsThePublicProfile() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String about = jdbc.queryForObject("SELECT about FROM school WHERE id = ?", String.class, LDA_BIN);
		try {
			mvc.perform(owner.auth(patch("/api/v1/schools/" + LDA + "/profile")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"about\":\"New about text.\",\"languages\":[\"en\",\"si\"],\"yearsActive\":15}"))
				.andExpect(status().isNoContent());
			mvc.perform(get("/api/v1/public/schools/lanka-drive-academy"))
				.andExpect(jsonPath("$.school.about").value("New about text."))
				.andExpect(jsonPath("$.school.languages[0]").value("en"))
				.andExpect(jsonPath("$.school.yearsActive").value(15));
			mvc.perform(owner.auth(patch("/api/v1/schools/" + LDA + "/profile")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"languages\":[]}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.parameter").value("languages"));
		}
		finally {
			mvc.perform(owner.auth(patch("/api/v1/schools/" + LDA + "/profile")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"about\":" + tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(about)
						+ ",\"languages\":[\"si\",\"en\",\"ta\"],\"yearsActive\":14}"))
				.andExpect(status().isNoContent());
		}
	}

	@Test
	void anAddedInstructorCanBeBookedAndSignsInToTheApp() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String expiry = LocalDate.now(ZoneId.of("Asia/Colombo")).plusYears(2).toString();
		String body = """
				{"branchId":"%s","name":"Nimal Silva","gender":"male","phone":"077 555 0721","licenceNo":"di-wp-9001","licenceExpiry":"%s",
				 "years":3,"languages":["si","en"],"classes":["B"]}""".formatted(Api.id("br-01"), expiry);
		try {
			var created = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/instructors")).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.licenceNo").value("DI-WP-9001"))
				.andReturn();
			String id = Api.read(created, "$.id");
			Integer windows = jdbc.queryForObject("SELECT COUNT(*) FROM instructor_availability WHERE instructor_id = ?", Integer.class,
					UuidBytes.of(java.util.UUID.fromString(id)));
			assertThat(windows).as("Mon-Sat, four day parts").isEqualTo(24);
			mvc.perform(get("/api/v1/public/schools/lanka-drive-academy")).andExpect(jsonPath("$.instructors[*].name", hasItem("Nimal Silva")));
			var nimal = api.signInFresh("077 555 0721");
			mvc.perform(nimal.auth(get("/api/v1/instructor/me/portal"))).andExpect(status().isOk());

			mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/instructors")).contentType(MediaType.APPLICATION_JSON)
					.content(body.replace("077 555 0721", "077 555 0722")))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("duplicate-licence"));

			// Renewal: a new expiry date.
			String renewed = LocalDate.now(ZoneId.of("Asia/Colombo")).plusYears(5).toString();
			mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/instructors/" + id)).contentType(MediaType.APPLICATION_JSON)
					.content(body.replace(expiry, renewed)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.licenceExpiry").value(renewed));

			mvc.perform(owner.auth(delete("/api/v1/schools/" + LDA + "/instructors/" + id))).andExpect(status().isNoContent());
			mvc.perform(get("/api/v1/public/schools/lanka-drive-academy")).andExpect(jsonPath("$.instructors[*].name", not(hasItem("Nimal Silva"))));
			mvc.perform(api.signInFresh("077 555 0721").auth(get("/api/v1/instructor/me/portal"))).andExpect(status().isForbidden());
		}
		finally {
			jdbc.update("DELETE FROM membership WHERE user_id = (SELECT id FROM user_account WHERE phone = '+94775550721')");
			jdbc.update("DELETE FROM instructor WHERE licence_no = 'DI-WP-9001'");
		}
	}

	@Test
	void anInstructorWithStudentsCantBeRemoved() throws Exception {
		mvc.perform(api.signIn(Api.OWNER).auth(delete("/api/v1/schools/" + LDA + "/instructors/" + Api.id("ins-02"))))
			.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("instructor-in-use"));
	}

	@Test
	void searchByClassFollowsThePackages() throws Exception {
		var owner = api.signIn(Api.OWNER);
		mvc.perform(get("/api/v1/public/schools?cls=C")).andExpect(jsonPath("$[*].slug", not(hasItem("lanka-drive-academy"))));
		try {
			mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/packages")).contentType(MediaType.APPLICATION_JSON).content("""
					{"cls":"C","name":"Lorry — manual","transmission":"manual","lessons":20,"theoryHours":10,"durationWeeks":12,"price":95000}"""))
				.andExpect(status().isCreated());
			mvc.perform(get("/api/v1/public/schools?cls=C")).andExpect(jsonPath("$[*].slug", hasItem("lanka-drive-academy")));
		}
		finally {
			jdbc.update("DELETE FROM training_package WHERE school_id = ? AND name = 'Lorry — manual'", LDA_BIN);
		}
	}
}
