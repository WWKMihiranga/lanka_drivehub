package lk.drivehub.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Each portal snapshot is the frontend's DemoData, cut down on the server to what the caller may see. */
@ApiTest
class PortalAccessTests {

	static final String LDA = Api.id("sch-01").toString();

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	org.springframework.jdbc.core.JdbcTemplate jdbc;

	@Test
	void ownerSeesTheirSchoolOnlyWithLicenceDetails() throws Exception {
		var owner = api.signIn(Api.OWNER);
		var r = mvc.perform(owner.auth(get("/api/v1/schools/" + LDA + "/portal")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.schools", hasSize(1)))
			.andExpect(jsonPath("$.schools[0].name").value("Lanka Drive Academy"))
			.andExpect(jsonPath("$.enrolments[*].schoolId", everyItem(is(LDA))))
			.andExpect(jsonPath("$.events[*].schoolId", everyItem(is(LDA))))
			.andExpect(jsonPath("$.payments[*].schoolId", everyItem(is(LDA))))
			.andExpect(jsonPath("$.instructors[0].licenceNo", notNullValue()))
			.andExpect(jsonPath("$.vehicles[0].insuranceExpiry", notNullValue()))
			.andReturn();
		List<String> enrolled = Api.read(r, "$.enrolments[*].studentId");
		List<String> students = Api.read(r, "$.students[*].id");
		assertThat(students).containsExactlyInAnyOrderElementsOf(new java.util.LinkedHashSet<>(enrolled));
		List<String> statuses = Api.read(r, "$.payments[*].status");
		assertThat(statuses).contains("paid", "due", "overdue");
	}

	@Test
	void ownerCantOpenAnotherSchool() throws Exception {
		var owner = api.signIn(Api.OWNER);
		mvc.perform(owner.auth(get("/api/v1/schools/" + Api.id("sch-02") + "/portal"))).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("forbidden"));
	}

	@Test
	void studentsAndInstructorsCantOpenTheSchoolPortal() throws Exception {
		mvc.perform(api.signIn("072 564 8768").auth(get("/api/v1/schools/" + LDA + "/portal"))).andExpect(status().isForbidden());
		mvc.perform(api.signIn(Api.INSTRUCTOR).auth(get("/api/v1/schools/" + LDA + "/portal"))).andExpect(status().isForbidden());
	}

	@Test
	void studentSeesBothSchoolsButNoInstructorLicences() throws Exception {
		mvc.perform(api.signIn("072 564 8768").auth(get("/api/v1/me/portal")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.students", hasSize(1)))
			.andExpect(jsonPath("$.students[0].name").value("Dilini Fernando"))
			.andExpect(jsonPath("$.schools", hasSize(2)))
			.andExpect(jsonPath("$.instructors[0].licenceNo").doesNotExist())
			.andExpect(jsonPath("$.enrolments[0].skills.mirrors").value(5));
	}

	@Test
	void instructorSeesTheirOwnLessons() throws Exception {
		String chandani = Api.id("ins-02").toString();
		mvc.perform(api.signIn(Api.INSTRUCTOR).auth(get("/api/v1/instructor/me/portal")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.events[*].instructorId", everyItem(is(chandani))))
			.andExpect(jsonPath("$.payments", hasSize(0)));
	}

	@Test
	void adminSeesEverySchoolAndCanApproveThePendingOne() throws Exception {
		var admin = api.admin();
		mvc.perform(admin.auth(get("/api/v1/admin/portal"))).andExpect(status().isOk()).andExpect(jsonPath("$.schools", hasSize(8)))
			.andExpect(jsonPath("$.students", hasSize(0)));
		String pending = Api.id("sch-08").toString();
		mvc.perform(admin.auth(post("/api/v1/admin/schools/" + pending + "/status")).contentType(MediaType.APPLICATION_JSON)
				.content(Api.json("status", "active"))).andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/public/schools/pearl-city-heavy-vehicles")).andExpect(status().isOk())
			.andExpect(jsonPath("$.school.verified").value(true));
		// "Back to pending" is not an admin decision (see AdminPlatformTests); restore the demo state directly.
		mvc.perform(admin.auth(post("/api/v1/admin/schools/" + pending + "/status")).contentType(MediaType.APPLICATION_JSON)
				.content(Api.json("status", "pending"))).andExpect(status().isConflict());
		jdbc.update("UPDATE school SET status = 'pending', verified = FALSE, approved_at = NULL WHERE id = ?",
				lk.drivehub.shared.persistence.UuidBytes.of(Api.id("sch-08")));
		mvc.perform(api.signIn(Api.OWNER).auth(get("/api/v1/admin/portal"))).andExpect(status().isForbidden());
	}
}
