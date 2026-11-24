package lk.drivehub.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** Calendar: theory classes, DMT tests, trials and medicals; moving lessons; recording results. Uses its own walk-ins and far-off dates. */
@ApiTest
class AppointmentTests {

	static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
	static final String LDA = Api.id("sch-01").toString();
	static final String CAR_MANUAL = Api.id("pkg-01-1").toString();

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	private String walkIn(String phone, int deposit) throws Exception {
		var r = mvc.perform(api.signIn(Api.OWNER).auth(post("/api/v1/schools/" + LDA + "/enrolments")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Appointment Test\",\"phone\":\"%s\",\"packageId\":\"%s\",\"deposit\":%d,\"method\":\"cash\"}".formatted(phone,
						CAR_MANUAL, deposit)))
			.andExpect(status().isCreated()).andReturn();
		return Api.read(r, "$.enrolmentId");
	}

	private static String at(int weeks, DayOfWeek day, int hour) {
		return LocalDate.now(COLOMBO).plusWeeks(weeks).with(TemporalAdjusters.nextOrSame(day)).atTime(LocalTime.of(hour, 0)).atZone(COLOMBO)
			.toInstant().toString();
	}

	private String stage(String enrolment) {
		return jdbc.queryForObject("SELECT stage FROM enrolment WHERE id = ?", String.class, UuidBytes.of(UUID.fromString(enrolment)));
	}

	@Test
	void writtenTestIsBookedAndItsResultMovesTheStudentOn() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String e = walkIn("077 666 0901", 20000);
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + e + "/stage")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"to\":\"written\"}")).andExpect(status().isOk());
		var r = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/appointments")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"type\":\"written\",\"enrolmentId\":\"%s\",\"start\":\"%s\",\"note\":\"DMT Werahera, gate 2\"}".formatted(e,
						at(20, DayOfWeek.WEDNESDAY, 9))))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.type").value("written"))
			.andExpect(jsonPath("$.title").value("DMT written test"))
			.andReturn();
		String event = Api.read(r, "$.id");
		Integer told = jdbc.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE phone = '+94776660901' AND template_key = 'exam.booked'",
				Integer.class);
		assertThat(told).isEqualTo(1);

		// The same student can't be in two places at once.
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/appointments")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"type\":\"medical\",\"enrolmentId\":\"%s\",\"start\":\"%s\"}".formatted(e, at(20, DayOfWeek.WEDNESDAY, 9))))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.problems", hasItem("student_busy")));

		// Failed once: counted, still at the written stage. Then a retake is passed on another day.
		mvc.perform(owner.auth(post("/api/v1/events/" + event + "/result")).contentType(MediaType.APPLICATION_JSON).content("{\"passed\":false}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("completed"));
		assertThat(stage(e)).isEqualTo("written");
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + e + "/result")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"test\":\"written\",\"passed\":true}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.writtenAttempts").value(2));
		assertThat(stage(e)).isEqualTo("permit");
	}

	@Test
	void theoryClassesListTheirStudentsAndCheckTheInstructor() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String a = walkIn("077 666 0902", 20000);
		String b = walkIn("077 666 0903", 20000);
		String when = at(21, DayOfWeek.SATURDAY, 9);
		var r = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/appointments")).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"type":"theory","start":"%s","minutes":120,"branchId":"%s","instructorId":"%s","capacity":12,"enrolmentIds":["%s","%s"]}"""
					.formatted(when, Api.id("br-01"), Api.id("ins-04"), a, b)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.capacity").value(12))
			.andReturn();
		assertThat((java.util.List<?>) Api.read(r, "$.attendees")).hasSize(2);
		mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/appointments")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"type\":\"theory\",\"start\":\"%s\",\"branchId\":\"%s\",\"instructorId\":\"%s\"}".formatted(when, Api.id("br-01"),
						Api.id("ins-04"))))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.problems", hasItem("instructor_busy")));
	}

	@Test
	void lessonsAreMovedWithTheSameChecksAsANewBooking() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String e = walkIn("077 666 0904", 20000);
		for (String s : java.util.List.of("written", "permit")) {
			mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/enrolments/" + e + "/stage")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"to\":\"" + s + "\"}")).andExpect(status().isOk());
		}
		var r = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/lessons")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"enrolmentId\":\"%s\",\"start\":\"%s\",\"vehicleId\":\"%s\"}".formatted(e, at(7, DayOfWeek.THURSDAY, 8),
						Api.id("veh-01"))))
			.andExpect(status().isCreated()).andReturn();
		String lesson = Api.read(r, "$.id");
		String later = at(7, DayOfWeek.THURSDAY, 10);
		mvc.perform(owner.auth(post("/api/v1/events/" + lesson + "/reschedule")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"start\":\"" + later + "\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.start").value(later));
		// Sunday: the school is closed.
		mvc.perform(owner.auth(post("/api/v1/events/" + lesson + "/reschedule")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"start\":\"" + at(7, DayOfWeek.SUNDAY, 10) + "\"}"))
			.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("slot-unavailable"));
		Integer moved = jdbc.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE phone = '+94776660904' AND template_key = 'lesson.moved'",
				Integer.class);
		assertThat(moved).isEqualTo(1);
	}
}
