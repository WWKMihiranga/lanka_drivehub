package lk.drivehub.platform;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Admin team, lead follow-up, a school's own licence rules, and a new school registering itself. */
@ApiTest
class AdminToolsTests {

	static final String LDA = Api.id("sch-01").toString();

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void adminsAddAnotherAdminWhoSignsInAndChangesTheirPassword() throws Exception {
		var nadia = api.admin();
		try {
			var r = mvc.perform(nadia.auth(post("/api/v1/admin/admins")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Ravi\",\"email\":\"Ravi@DriveHub.lk\",\"password\":\"first-password-1\"}"))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.email").value("ravi@drivehub.lk")).andReturn();
			String ravi = Api.read(r, "$.id");
			var login = mvc.perform(post("/api/v1/auth/password").contentType(MediaType.APPLICATION_JSON)
					.content("{\"email\":\"ravi@drivehub.lk\",\"password\":\"first-password-1\"}"))
				.andExpect(status().isOk()).andReturn();
			var session = Api.session(login);
			mvc.perform(session.auth(post("/api/v1/auth/password/change")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"current\":\"wrong\",\"next\":\"second-password-2\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.parameter").value("current"));
			mvc.perform(session.auth(post("/api/v1/auth/password/change")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"current\":\"first-password-1\",\"next\":\"second-password-2\"}"))
				.andExpect(status().isNoContent());
			mvc.perform(session.auth(delete("/api/v1/admin/admins/" + ravi))).andExpect(status().isConflict());
			mvc.perform(nadia.auth(get("/api/v1/admin/admins"))).andExpect(jsonPath("$[*].email", hasItem("ravi@drivehub.lk")));
			mvc.perform(nadia.auth(delete("/api/v1/admin/admins/" + ravi))).andExpect(status().isNoContent());
			mvc.perform(api.signIn(Api.OWNER).auth(get("/api/v1/admin/admins"))).andExpect(status().isForbidden());
		}
		finally {
			jdbc.update("DELETE FROM membership WHERE user_id = (SELECT id FROM user_account WHERE email = 'ravi@drivehub.lk')");
			jdbc.update("DELETE FROM refresh_token WHERE user_id = (SELECT id FROM user_account WHERE email = 'ravi@drivehub.lk')");
			jdbc.update("DELETE FROM user_account WHERE email = 'ravi@drivehub.lk'");
		}
	}

	@Test
	void leadsAreFollowedUp() throws Exception {
		mvc.perform(post("/api/v1/public/leads").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Lead Test\",\"school\":\"Test Driving\",\"phone\":\"077 666 1101\",\"town\":\"Galle\"}"))
			.andExpect(status().isCreated());
		String id = UuidBytes.from(jdbc.queryForObject("SELECT id FROM sales_lead WHERE name = 'Lead Test'", byte[].class)).toString();
		try {
			mvc.perform(api.admin().auth(patch("/api/v1/admin/leads/" + id)).contentType(MediaType.APPLICATION_JSON)
					.content("{\"status\":\"contacted\",\"note\":\"Called, demo on Friday\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("contacted"))
				.andExpect(jsonPath("$.note").value("Called, demo on Friday"));
			mvc.perform(api.admin().auth(patch("/api/v1/admin/leads/" + id)).contentType(MediaType.APPLICATION_JSON)
					.content("{\"status\":\"maybe\"}"))
				.andExpect(status().isBadRequest());
		}
		finally {
			jdbc.update("DELETE FROM sales_lead WHERE name = 'Lead Test'");
		}
	}

	@Test
	void aSchoolCanHaveItsOwnIntakeCap() throws Exception {
		var admin = api.admin();
		try {
			mvc.perform(admin.auth(put("/api/v1/admin/schools/" + LDA + "/licence-rules")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"noviceMonthlyCap\":60}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.key == 'noviceMonthlyCap')].override", hasItem(60)));
			mvc.perform(admin.auth(put("/api/v1/admin/schools/" + LDA + "/licence-rules")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"noviceMonthlyCap\":null}"))
				.andExpect(status().isOk());
			mvc.perform(admin.auth(get("/api/v1/admin/schools/" + LDA + "/licence-rules")))
				.andExpect(jsonPath("$[?(@.override)]").isEmpty()); // back on the platform default
		}
		finally {
			jdbc.update("DELETE FROM licence_rule WHERE school_id = ?", UuidBytes.of(Api.id("sch-01")));
		}
	}

	@Test
	void aNewSchoolRegistersAndIsSetUpWhilePending() throws Exception {
		var applicant = api.signInFresh("077 666 1201");
		try {
			var r = mvc.perform(applicant.auth(post("/api/v1/me/school-application")).contentType(MediaType.APPLICATION_JSON).content("""
					{"name":"Galle Fort Driving School","town":"Galle","district":"Galle","dmtReg":"dmt/sp/ds/0999","phone":"091 223 4455",
					 "languages":["si","en"],"ownerName":"Kumari Jayasinghe","address":"12 Church St, Galle","location":"6.0270, 80.2170"}"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.slug").value("galle-fort-driving-school"))
				.andExpect(jsonPath("$.status").value("pending"))
				.andReturn();
			String school = Api.read(r, "$.schoolId");
			var owner = api.signInFresh("077 666 1201");
			mvc.perform(owner.auth(get("/api/v1/schools/" + school + "/portal")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.branches[0].town").value("Galle"))
				.andExpect(jsonPath("$.schools[0].status").value("pending"));
			mvc.perform(get("/api/v1/public/schools/galle-fort-driving-school")).andExpect(status().isNotFound());
			mvc.perform(api.admin().auth(get("/api/v1/admin/portal"))).andExpect(jsonPath("$.schools[*].name", hasItem("Galle Fort Driving School")));
			mvc.perform(owner.auth(post("/api/v1/me/school-application")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Second\"}"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("already-owner"));
		}
		finally {
			byte[] id = jdbc.query("SELECT id FROM school WHERE slug = 'galle-fort-driving-school'", (rs, i) -> rs.getBytes(1)).stream().findFirst()
				.orElse(null);
			if (id != null) {
				for (String t : new String[] { "membership", "staff_member", "branch", "school_settings", "school_language", "audit_log" }) {
					jdbc.update("DELETE FROM " + t + " WHERE school_id = ?", (Object) id);
				}
				jdbc.update("DELETE FROM school WHERE id = ?", (Object) id);
			}
		}
	}
}
