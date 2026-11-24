package lk.drivehub.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Phase 6: the owner's settings, packages, staff, leave approval and reminders. Each test restores what it changes. */
@ApiTest
class OwnerToolsTests {

	static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
	static final String LDA = Api.id("sch-01").toString();

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void ownerChangesBookingRulesWithinTheSliderRanges() throws Exception {
		var owner = api.signIn(Api.OWNER);
		try {
			mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/settings")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"cancelCutoffHours\":24,\"depositPercent\":40}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cancelCutoffHours").value(24))
				.andExpect(jsonPath("$.depositPercent").value(40));
			mvc.perform(owner.auth(get("/api/v1/schools/" + LDA + "/portal")))
				.andExpect(jsonPath("$.settings.cancelCutoffHours").value(24))
				.andExpect(jsonPath("$.settings.bookingBalanceLimit").value(25000));
			mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/settings")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"depositPercent\":7}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.parameter").value("depositPercent"));
		}
		finally {
			mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/settings")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"cancelCutoffHours\":12,\"depositPercent\":30}")).andExpect(status().isOk());
		}
	}

	@Test
	void onlyTheOwnerChangesRulesNotTheFrontDesk() throws Exception {
		mvc.perform(api.signIn(Api.FRONT_DESK).auth(put("/api/v1/schools/" + LDA + "/settings")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"cancelCutoffHours\":24}"))
			.andExpect(status().isForbidden());
	}

	@Test
	void theBalanceLimitIsPerSchoolAndBlocksBookings() throws Exception {
		var owner = api.signIn(Api.OWNER);
		LocalDate day = LocalDate.now(COLOMBO).plusWeeks(11).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
		String start = day.atTime(LocalTime.of(8, 30)).atZone(COLOMBO).toInstant().toString();
		// Kasun (enr-02) owes something; a limit of 0 means any balance blocks new lessons.
		String body = "{\"enrolmentId\":\"" + Api.id("enr-02") + "\",\"start\":\"" + start + "\",\"vehicleId\":\"" + Api.id("veh-01") + "\"}";
		try {
			mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/settings")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"bookingBalanceLimit\":0}")).andExpect(status().isOk());
			mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.problems", hasItems("balance")));
		}
		finally {
			mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/settings")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"bookingBalanceLimit\":25000}")).andExpect(status().isOk());
		}
	}

	@Test
	void taglineShowsOnThePublicProfile() throws Exception {
		var owner = api.signIn(Api.OWNER);
		try {
			mvc.perform(owner.auth(patch("/api/v1/schools/" + LDA + "/profile")).contentType(MediaType.APPLICATION_JSON)
					.content(Api.json("tagline", "Patient instructors, real Colombo roads."))).andExpect(status().isNoContent());
			mvc.perform(get("/api/v1/public/schools/lanka-drive-academy"))
				.andExpect(jsonPath("$.school.tagline").value("Patient instructors, real Colombo roads."));
		}
		finally {
			mvc.perform(owner.auth(patch("/api/v1/schools/" + LDA + "/profile")).contentType(MediaType.APPLICATION_JSON)
					.content(Api.json("tagline", "Calm instructors, real Colombo roads."))).andExpect(status().isNoContent());
		}
	}

	@Test
	void hiddenPackagesLeaveThePublicProfileAndCantBeEnrolledInOnline() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String bike = Api.id("pkg-01-3").toString();
		try {
			mvc.perform(owner.auth(patch("/api/v1/schools/" + LDA + "/packages/" + bike)).contentType(MediaType.APPLICATION_JSON)
					.content("{\"visible\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.visible").value(false));
			mvc.perform(get("/api/v1/public/schools/lanka-drive-academy")).andExpect(jsonPath("$.packages[*].id", not(hasItems(bike))));
			var learner = api.signInFresh("077 888 0601");
			mvc.perform(learner.auth(post("/api/v1/me/enrolments")).contentType(MediaType.APPLICATION_JSON).content("""
					{"schoolSlug":"lanka-drive-academy","packageId":"%s","name":"Hidden Package","nic":"199812345678","dob":"1998-01-01","consent":true}"""
				.formatted(bike))).andExpect(status().isNotFound());
			// The owner still sees it (to show it again).
			mvc.perform(owner.auth(get("/api/v1/schools/" + LDA + "/portal"))).andExpect(jsonPath("$.packages[*].id", hasItems(bike)));
		}
		finally {
			mvc.perform(owner.auth(patch("/api/v1/schools/" + LDA + "/packages/" + bike)).contentType(MediaType.APPLICATION_JSON)
					.content("{\"visible\":true}")).andExpect(status().isOk());
		}
	}

	@Test
	void staffRosterComesFromTheDatabaseOwnerFirst() throws Exception {
		// Office staff (owner, front desk, accountant), then every active instructor.
		mvc.perform(api.signIn(Api.OWNER).auth(get("/api/v1/schools/" + LDA + "/portal")))
			.andExpect(jsonPath("$.staff", hasSize(7)))
			.andExpect(jsonPath("$.staff[3].role").value("instructor"))
			.andExpect(jsonPath("$.staff[0].name").value("Pradeep Rodrigo"))
			.andExpect(jsonPath("$.staff[0].role").value("owner"));
	}

	@Test
	void approvedLeaveBlocksThatDayAndCanOnlyBeDecidedOnce() throws Exception {
		var chandani = api.signIn(Api.INSTRUCTOR);
		var desk = api.signIn(Api.FRONT_DESK);
		LocalDate day = LocalDate.now(COLOMBO).plusWeeks(12).with(TemporalAdjusters.nextOrSame(DayOfWeek.WEDNESDAY));
		var created = mvc.perform(chandani.auth(post("/api/v1/instructor/me/leave")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"date\":\"" + day + "\",\"reason\":\"Family wedding\"}")).andExpect(status().isCreated()).andReturn();
		String leaveId = Api.read(created, "$.id");
		mvc.perform(desk.auth(get("/api/v1/schools/" + LDA + "/portal")))
			.andExpect(jsonPath("$.leave[?(@.id == '" + leaveId + "')].status").value(hasItems("requested")));
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/leave/" + leaveId + "/decision")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"approve\":true}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("approved"));
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/leave/" + leaveId + "/decision")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"approve\":false}")).andExpect(status().isUnprocessableContent());
		String start = day.atTime(LocalTime.of(9, 30)).atZone(COLOMBO).toInstant().toString();
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON).content(
				"{\"enrolmentId\":\"" + Api.id("enr-01") + "\",\"start\":\"" + start + "\",\"instructorId\":\"" + Api.id("ins-02") + "\",\"vehicleId\":\""
						+ Api.id("veh-02") + "\"}"))
			.andExpect(jsonPath("$.problems", hasItems("instructor_leave")));
		// Another school's office can't decide it.
		mvc.perform(desk.auth(post("/api/v1/schools/" + Api.id("sch-02") + "/leave/" + leaveId + "/decision"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"approve\":true}")).andExpect(status().isForbidden());
	}

	@Test
	void remindersAreSentBySms() throws Exception {
		var desk = api.signIn(Api.FRONT_DESK);
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + Api.id("enr-05") + "/reminder")))
			.andExpect(status().isOk()).andExpect(jsonPath("$.sent").value(1));
		var sent = mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/payments/reminders"))).andExpect(status().isOk()).andReturn();
		int n = Api.read(sent, "$.sent");
		assertThat(n).isGreaterThanOrEqualTo(3); // enr-05, enr-13 and enr-19 are overdue in the demo
		Integer logged = jdbc.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE template_key = 'payment.overdue'", Integer.class);
		assertThat(logged).isGreaterThanOrEqualTo(n);
	}
}
