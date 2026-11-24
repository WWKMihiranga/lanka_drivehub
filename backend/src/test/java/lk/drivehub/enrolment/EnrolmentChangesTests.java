package lk.drivehub.enrolment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Student file: change instructor or package, cancel an enrolment, refund a payment; Vehicles page: retire. Uses its own walk-ins. */
@ApiTest
class EnrolmentChangesTests {

	static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
	static final String LDA = Api.id("sch-01").toString();
	static final String CAR_MANUAL = Api.id("pkg-01-1").toString(); // Rs 38,500
	static final String CAR_AUTO = Api.id("pkg-01-2").toString(); // Rs 44,000
	static final String BIKE = Api.id("pkg-01-3").toString(); // Rs 18,500, class A

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	private String walkIn(String phone, String pkg, int deposit) throws Exception {
		var r = mvc.perform(api.signIn(Api.OWNER).auth(post("/api/v1/schools/" + LDA + "/enrolments")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Change Test\",\"phone\":\"%s\",\"packageId\":\"%s\",\"deposit\":%d,\"method\":\"cash\"}".formatted(phone, pkg, deposit)))
			.andExpect(status().isCreated()).andReturn();
		return Api.read(r, "$.enrolmentId");
	}

	private BigDecimal owed(String enrolmentId) {
		return jdbc.queryForObject("""
				SELECT COALESCE(SUM(i.amount - COALESCE((SELECT SUM(a.amount) FROM payment_allocation a WHERE a.instalment_id = i.id), 0)), 0)
				FROM instalment i WHERE i.enrolment_id = ? AND i.status = 'due'""", BigDecimal.class, bin(enrolmentId));
	}

	private static byte[] bin(String id) {
		return UuidBytes.of(UUID.fromString(id));
	}

	@Test
	void changingThePackageRecalculatesWhatIsOwedAndCanReassignTheInstructor() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String e = walkIn("077 666 0801", CAR_MANUAL, 10000);
		assertThat(owed(e)).isEqualByComparingTo("28500");
		mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/enrolments/" + e + "/package")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"packageId\":\"" + CAR_AUTO + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(44000))
			.andExpect(jsonPath("$.lessonsTotal").value(20));
		assertThat(owed(e)).isEqualByComparingTo("34000");

		// Motorcycle: Chandani (B only) can't teach it, so someone who teaches class A takes over.
		mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/enrolments/" + e + "/instructor")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"instructorId\":\"" + Api.id("ins-02") + "\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.instructorId").value(Api.id("ins-02").toString()));
		mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/enrolments/" + e + "/package")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"packageId\":\"" + BIKE + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.instructorId").value(org.hamcrest.Matchers.not(Api.id("ins-02").toString())));
		assertThat(owed(e)).isEqualByComparingTo("8500");

		mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/enrolments/" + e + "/instructor")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"instructorId\":\"" + Api.id("ins-02") + "\"}"))
			.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("instructor-class"));
	}

	@Test
	void cancellingAnEnrolmentClearsTheBalanceAndUpcomingLessons() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String e = walkIn("077 666 0802", CAR_MANUAL, 20000);
		for (String stage : java.util.List.of("written", "permit")) { // lessons need a learner's permit
			mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + e + "/stage")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"to\":\"" + stage + "\"}")).andExpect(status().isOk());
		}
		LocalDate day = LocalDate.now(COLOMBO).plusWeeks(9).with(TemporalAdjusters.nextOrSame(DayOfWeek.TUESDAY));
		String start = day.atTime(LocalTime.of(15, 0)).atZone(COLOMBO).toInstant().toString();
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"enrolmentId\":\"%s\",\"start\":\"%s\",\"vehicleId\":\"%s\"}".formatted(e, start, Api.id("veh-01"))))
			.andExpect(status().isCreated());

		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + e + "/cancel")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\":\"Moved abroad\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("cancelled"));
		assertThat(owed(e)).isEqualByComparingTo("0");
		Integer upcoming = jdbc.queryForObject("SELECT COUNT(*) FROM calendar_event WHERE enrolment_id = ? AND status = 'scheduled'", Integer.class,
				bin(e));
		assertThat(upcoming).isZero();
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + e + "/cancel")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\":\"Again\"}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("enrolment-closed"));
	}

	@Test
	void aRefundIsOwedAgainUnlessTheEnrolmentWasCancelled() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String e = walkIn("077 666 0803", CAR_MANUAL, 10000);
		String payment = UuidBytes.from(jdbc.queryForObject("SELECT id FROM payment WHERE enrolment_id = ? AND status = 'paid'", byte[].class, bin(e)))
			.toString();
		mvc.perform(api.signIn(Api.FRONT_DESK).auth(post("/api/v1/schools/" + LDA + "/payments/" + payment + "/refund"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Recorded twice\"}"))
			.andExpect(status().isForbidden());
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/payments/" + payment + "/refund")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\":\"Recorded twice\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("refunded"));
		assertThat(owed(e)).isEqualByComparingTo("38500");
		BigDecimal paid = jdbc.queryForObject("SELECT paid FROM enrolment WHERE id = ?", BigDecimal.class, bin(e));
		assertThat(paid).isEqualByComparingTo("0");
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/payments/" + payment + "/refund")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\":\"Again\"}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("not-refundable"));
	}

	@Test
	void aVehicleIsRetiredOnlyWithoutUpcomingLessons() throws Exception {
		var owner = api.signIn(Api.OWNER);
		mvc.perform(owner.auth(delete("/api/v1/schools/" + LDA + "/vehicles/" + Api.id("veh-01"))))
			.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("vehicle-in-use"));
		String next = LocalDate.now(COLOMBO).plusYears(1).toString();
		var r = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/vehicles")).contentType(MediaType.APPLICATION_JSON).content("""
				{"branchId":"%s","reg":"WP CAR-9100","model":"Old Car","cls":"B","transmission":"manual",
				 "revenueExpiry":"%s","insuranceExpiry":"%s","emissionExpiry":"%s"}""".formatted(Api.id("br-01"), next, next, next)))
			.andExpect(status().isCreated()).andReturn();
		String id = Api.read(r, "$.id");
		try {
			mvc.perform(owner.auth(delete("/api/v1/schools/" + LDA + "/vehicles/" + id))).andExpect(status().isNoContent());
			mvc.perform(owner.auth(get("/api/v1/schools/" + LDA + "/portal")))
				.andExpect(jsonPath("$.vehicles[?(@.id == '" + id + "')].status", org.hamcrest.Matchers.hasItem("retired")));
		}
		finally {
			jdbc.update("DELETE FROM vehicle WHERE id = ?", bin(id));
		}
	}
}
