package lk.drivehub.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Booking rules and the no-double-booking guarantee. Dates are weeks ahead, clear of the seeded ±3 weeks. */
@ApiTest
class BookingTests {

	static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
	static final String LDA = Api.id("sch-01").toString();
	static final String DILINI_LDA = Api.id("enr-01").toString(); // car, automatic, instructor Chandani (ins-02)
	static final String CHANDANI = Api.id("ins-02").toString();
	static final String VITZ = Api.id("veh-02").toString(); // car, automatic
	static final String HONDA_CD = Api.id("veh-05").toString(); // motorcycle

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	/** A weekday n weeks ahead. */
	static LocalDate day(int weeksAhead, DayOfWeek dow) {
		return LocalDate.now(COLOMBO).plusWeeks(weeksAhead).with(TemporalAdjusters.nextOrSame(dow));
	}

	static String at(LocalDate d, int h, int m) {
		return d.atTime(LocalTime.of(h, m)).atZone(COLOMBO).toInstant().toString();
	}

	String schoolBooking(String start, String vehicle) {
		return """
				{"enrolmentId":"%s","start":"%s","instructorId":"%s","vehicleId":"%s"}""".formatted(DILINI_LDA, start, CHANDANI, vehicle);
	}

	@Test
	void frontDeskBooksAFreeSlotAndTheSameSlotThenClashesOnAllThree() throws Exception {
		var desk = api.signIn(Api.FRONT_DESK);
		String start = at(day(5, DayOfWeek.MONDAY), 7, 30);
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON).content(schoolBooking(start, VITZ)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.type").value("lesson"))
			.andExpect(jsonPath("$.title").value("Car lesson"))
			.andExpect(jsonPath("$.status").value("scheduled"));
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON).content(schoolBooking(start, VITZ)))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.code").value("slot-unavailable"))
			.andExpect(jsonPath("$.problems", hasItems("instructor_busy", "vehicle_busy", "student_busy")));
	}

	@Test
	void wrongVehicleClassIsRefused() throws Exception {
		var desk = api.signIn(Api.FRONT_DESK);
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON)
				.content(schoolBooking(at(day(5, DayOfWeek.TUESDAY), 9, 30), HONDA_CD)))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.problems", hasItems("vehicle_class")));
	}

	@Test
	void instructorHoursAndApprovedLeaveAreEnforced() throws Exception {
		var desk = api.signIn(Api.FRONT_DESK);
		// Sunday: no open hours.
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON)
				.content(schoolBooking(at(day(6, DayOfWeek.SUNDAY), 9, 0), VITZ)))
			.andExpect(jsonPath("$.problems", hasItems("instructor_unavailable")));
		// 7.30 pm: after the evening part ends at 7 pm.
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON)
				.content(schoolBooking(at(day(6, DayOfWeek.MONDAY), 19, 30), VITZ)))
			.andExpect(jsonPath("$.problems", hasItems("instructor_unavailable")));
		// 11.30 straddles morning and afternoon, which touch: bookable.
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON)
				.content(schoolBooking(at(day(6, DayOfWeek.WEDNESDAY), 11, 30), VITZ)))
			.andExpect(status().isCreated());
		// Approved leave blocks the whole day.
		LocalDate off = day(6, DayOfWeek.THURSDAY);
		jdbc.update("""
				INSERT INTO instructor_leave (id, instructor_id, school_id, leave_date, status, created_at, updated_at)
				VALUES (UUID_TO_BIN(UUID()), ?, ?, ?, 'approved', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", UuidBytes.of(Api.id("ins-02")),
				UuidBytes.of(Api.id("sch-01")), off);
		mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON)
				.content(schoolBooking(at(off, 9, 30), VITZ)))
			.andExpect(jsonPath("$.problems", hasItems("instructor_leave")));
	}

	@Test
	void instructorClosesSaturdayEveningAndItStopsBeingBookable() throws Exception {
		var chandani = api.signIn(Api.INSTRUCTOR);
		mvc.perform(chandani.auth(get("/api/v1/instructor/me/availability"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.open", hasSize(6))).andExpect(jsonPath("$.open[5][3]").value(true));
		String grid = "{\"open\":[[true,true,true,true],[true,true,true,true],[true,true,true,true],[true,true,true,true],[true,true,true,true],[true,true,true,false]]}";
		mvc.perform(chandani.auth(put("/api/v1/instructor/me/availability")).contentType(MediaType.APPLICATION_JSON).content(grid))
			.andExpect(status().isOk()).andExpect(jsonPath("$.open[5][3]").value(false));
		try {
			var desk = api.signIn(Api.FRONT_DESK);
			mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON)
					.content(schoolBooking(at(day(7, DayOfWeek.SATURDAY), 17, 0), VITZ)))
				.andExpect(jsonPath("$.problems", hasItems("instructor_unavailable")));
		}
		finally {
			mvc.perform(chandani.auth(put("/api/v1/instructor/me/availability")).contentType(MediaType.APPLICATION_JSON)
					.content(grid.replace("false", "true"))).andExpect(status().isOk());
		}
		LocalDate leaveDay = day(8, DayOfWeek.FRIDAY);
		mvc.perform(chandani.auth(post("/api/v1/instructor/me/leave")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"date\":\"" + leaveDay + "\"}")).andExpect(status().isCreated());
		mvc.perform(chandani.auth(post("/api/v1/instructor/me/leave")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"date\":\"" + leaveDay + "\"}")).andExpect(status().isConflict());
	}

	@Test
	void studentSeesSlotsAndBooksWithTheirRegularInstructorAndCar() throws Exception {
		var dilini = api.signIn("072 564 8768");
		LocalDate d = day(9, DayOfWeek.MONDAY);
		mvc.perform(dilini.auth(get("/api/v1/me/enrolments/" + DILINI_LDA + "/slots").param("date", d.toString())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(12)))
			.andExpect(jsonPath("$[0].ok").value(true));
		mvc.perform(dilini.auth(post("/api/v1/me/lessons")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"enrolmentId\":\"" + DILINI_LDA + "\",\"start\":\"" + at(d, 6, 30) + "\"}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.instructorId").value(CHANDANI))
			.andExpect(jsonPath("$.vehicleId").value(VITZ))
			.andExpect(jsonPath("$.pickup").value("Nugegoda junction"));
		mvc.perform(dilini.auth(get("/api/v1/me/enrolments/" + DILINI_LDA + "/slots").param("date", d.toString())))
			.andExpect(jsonPath("$[0].ok").value(false))
			.andExpect(jsonPath("$[0].problems", hasItems("instructor_busy", "vehicle_busy", "student_busy")));
	}

	@Test
	void studentsCantUseSomeoneElsesEnrolment() throws Exception {
		var dilini = api.signIn("072 564 8768");
		mvc.perform(dilini.auth(get("/api/v1/me/enrolments/" + Api.id("enr-02") + "/slots").param("date", day(9, DayOfWeek.MONDAY).toString())))
			.andExpect(status().isNotFound());
	}

	@Test
	void studentsCancelFreeOnlyBeforeTheCutoff() throws Exception {
		var dilini = api.signIn("072 564 8768");
		String soon = insertLesson(Instant.now().plusSeconds(3600));
		mvc.perform(dilini.auth(post("/api/v1/events/" + soon + "/cancel")))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.code").value("inside-cutoff"))
			.andExpect(jsonPath("$.cutoffHours").value(12));
		String later = insertLesson(Instant.now().plusSeconds(3 * 86400));
		mvc.perform(dilini.auth(post("/api/v1/events/" + later + "/cancel"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("cancelled"));
		// The office can still cancel inside the cut-off.
		var desk = api.signIn(Api.FRONT_DESK);
		mvc.perform(desk.auth(post("/api/v1/events/" + soon + "/cancel"))).andExpect(status().isOk());
	}

	@Test
	void parallelBookingsOfOneSlotProduceExactlyOneLesson() throws Exception {
		var desk = api.signIn(Api.FRONT_DESK);
		String body = schoolBooking(at(day(10, DayOfWeek.TUESDAY), 14, 0), VITZ);
		int n = 12;
		var pool = Executors.newFixedThreadPool(n);
		var go = new CountDownLatch(1);
		List<Future<Integer>> results = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			Callable<Integer> call = () -> {
				go.await();
				return mvc.perform(desk.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON).content(body))
					.andReturn().getResponse().getStatus();
			};
			results.add(pool.submit(call));
		}
		go.countDown();
		List<Integer> statuses = new ArrayList<>();
		for (var f : results) {
			statuses.add(f.get());
		}
		pool.shutdown();
		assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
		assertThat(statuses).filteredOn(s -> s == 422).hasSize(n - 1);
	}

	@Test
	void instructorFinishesTheirOwnLessonOnlyAndRepeatsAreHarmless() throws Exception {
		var chandani = api.signIn(Api.INSTRUCTOR);
		String mine = insertLessonFor("ins-02", Instant.now().plusSeconds(5 * 86400));
		String skills = "{\"skills\":{\"mirrors\":5,\"reverseParking\":4},\"note\":\"Great mirror checks.\"}";
		mvc.perform(chandani.auth(post("/api/v1/instructor/me/lessons/" + mine + "/complete")).contentType(MediaType.APPLICATION_JSON).content(skills))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("completed"));
		mvc.perform(chandani.auth(post("/api/v1/instructor/me/lessons/" + mine + "/complete")).contentType(MediaType.APPLICATION_JSON).content(skills))
			.andExpect(status().isOk());
		Integer reverse = jdbc.queryForObject("SELECT score FROM enrolment_skill WHERE enrolment_id = ? AND skill_key = 'reverseParking'",
				Integer.class, UuidBytes.of(Api.id("enr-01")));
		assertThat(reverse).isEqualTo(4);
		String sunils = insertLessonFor("ins-01", Instant.now().plusSeconds(5 * 86400 + 7200));
		mvc.perform(chandani.auth(post("/api/v1/instructor/me/lessons/" + sunils + "/complete")).contentType(MediaType.APPLICATION_JSON).content(skills))
			.andExpect(status().isNotFound());
	}

	@Test
	void attendanceIsRecordedOnceByStaff() throws Exception {
		var desk = api.signIn(Api.FRONT_DESK);
		String ev = insertLessonFor("ins-02", Instant.now().plusSeconds(6 * 86400));
		mvc.perform(desk.auth(post("/api/v1/events/" + ev + "/attendance")).contentType(MediaType.APPLICATION_JSON).content(Api.json("status", "no_show")))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("no_show"));
		mvc.perform(desk.auth(post("/api/v1/events/" + ev + "/attendance")).contentType(MediaType.APPLICATION_JSON).content(Api.json("status", "completed")))
			.andExpect(status().isUnprocessableContent());
		var dilini = api.signIn("072 564 8768");
		String other = insertLessonFor("ins-02", Instant.now().plusSeconds(6 * 86400 + 7200));
		mvc.perform(dilini.auth(post("/api/v1/events/" + other + "/attendance")).contentType(MediaType.APPLICATION_JSON).content(Api.json("status", "completed")))
			.andExpect(status().isForbidden());
	}

	private String insertLesson(Instant start) {
		return insertLessonFor("ins-02", start);
	}

	/** A scheduled lesson for Dilini at LDA, written directly (bypasses booking rules on purpose). */
	private String insertLessonFor(String instructor, Instant start) {
		var id = java.util.UUID.randomUUID();
		jdbc.update("""
				INSERT INTO calendar_event (id, school_id, type, title, start_at, end_at, status, student_id, enrolment_id, instructor_id,
				    created_at, updated_at)
				VALUES (?, ?, 'lesson', 'Car lesson', ?, ?, 'scheduled', ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", UuidBytes.of(id),
				UuidBytes.of(Api.id("sch-01")), java.sql.Timestamp.from(start), java.sql.Timestamp.from(start.plusSeconds(3600)),
				UuidBytes.of(Api.id("stu-01")), UuidBytes.of(Api.id("enr-01")), UuidBytes.of(Api.id(instructor)));
		return id.toString();
	}
}
