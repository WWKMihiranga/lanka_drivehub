package lk.drivehub.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Phase 8: the outbox, its rules (dedupe, reminder opt-out, plan allowance), the dispatcher and
 * the reminder / alert jobs. Each test uses its own records or restores what it changes.
 */
@ApiTest
class NotificationsTests {

	static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
	static final UUID LDA = Api.id("sch-01");
	static final String DILINI = "072 564 8768";

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	Notifier notifier;

	@Autowired
	OutboxDispatcher dispatcher;

	@Test
	void queuedMessagesAreSentOnceAndDuplicatesAreIgnored() {
		Sms m = Sms.to("+94770000101", "payment.receipt").param("ref", "T-1").param("amount", new java.math.BigDecimal("1500"))
			.param("school", "Test School").dedupe("test:receipt:1");
		assertThat(notifier.sms(m)).isEqualTo(Notifier.Outcome.QUEUED);
		assertThat(notifier.sms(m)).isEqualTo(Notifier.Outcome.DUPLICATE);
		dispatcher.dispatch(Instant.now().plusSeconds(1));
		assertThat(jdbc.queryForObject("SELECT status FROM notification_outbox WHERE dedupe_key = 'test:receipt:1'", String.class))
			.isEqualTo("sent");
		assertThat(jdbc.queryForObject("SELECT JSON_UNQUOTE(JSON_EXTRACT(params, '$.text')) FROM notification_outbox WHERE dedupe_key = 'test:receipt:1'",
				String.class)).isEqualTo("Receipt T-1: Rs 1,500 received by Test School. Thank you.");
	}

	@Test
	void signInCodesAreNotKeptInTheStoredParameters() throws Exception {
		api.signInFresh("077 000 0102");
		String params = jdbc.queryForObject("""
				SELECT JSON_EXTRACT(params, '$.params') FROM notification_outbox WHERE phone = '+94770000102' AND template_key = 'auth.otp'
				ORDER BY created_at DESC LIMIT 1""", String.class);
		assertThat(params).contains("minutes").doesNotContain("246810");
	}

	@Test
	void studentsCanTurnOffSmsRemindersButNotReceipts() throws Exception {
		var dilini = api.signIn(DILINI);
		UUID userId = UuidBytes.from(jdbc.queryForObject("SELECT user_id FROM student WHERE id = ?", byte[].class, UuidBytes.of(Api.id("stu-01"))));
		try {
			mvc.perform(dilini.auth(put("/api/v1/me/notification-prefs")).contentType(MediaType.APPLICATION_JSON).content("{\"sms\":false}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.sms").value(false));
			mvc.perform(dilini.auth(get("/api/v1/me/portal"))).andExpect(jsonPath("$.privacy.smsReminders").value(false));
			mvc.perform(dilini.auth(put("/api/v1/me/notification-prefs")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"sms\":true,\"whatsapp\":true}"))
				.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("whatsapp-unavailable"));

			Sms reminder = Sms.to("+94725648768", "lesson.reminder.2h").param("school", "LDA").param("time", java.time.LocalTime.of(8, 0))
				.param("instructor", "Chandani").user(userId).school(LDA);
			assertThat(notifier.sms(reminder.kind(Sms.Kind.REMINDER).dedupe("test:optout:1"))).isEqualTo(Notifier.Outcome.OPTED_OUT);
			assertThat(notifier.sms(reminder.kind(Sms.Kind.TRANSACTIONAL).dedupe("test:optout:2"))).isEqualTo(Notifier.Outcome.QUEUED);
			assertThat(jdbc.queryForObject("SELECT CONCAT(status, '/', last_error) FROM notification_outbox WHERE dedupe_key = 'test:optout:1'",
					String.class)).isEqualTo("skipped/opted-out");
		}
		finally {
			mvc.perform(dilini.auth(put("/api/v1/me/notification-prefs")).contentType(MediaType.APPLICATION_JSON).content("{\"sms\":true}"))
				.andExpect(status().isOk());
		}
	}

	@Test
	void remindersStopWhenTheSchoolsPlanAllowanceIsUsed() {
		String planCode = jdbc.queryForObject("SELECT p.code FROM school s JOIN plan p ON p.id = s.plan_id WHERE s.id = ?", String.class,
				UuidBytes.of(LDA));
		Integer before = jdbc.queryForObject("SELECT sms_per_month FROM plan WHERE code = ?", Integer.class, planCode);
		try {
			jdbc.update("UPDATE plan SET sms_per_month = 1 WHERE code = ?", planCode); // LDA has sent more than one this month
			Sms m = Sms.to("+94770000103", "lesson.reminder.2h").param("school", "LDA").param("time", java.time.LocalTime.NOON)
				.param("instructor", "Sunil").school(LDA);
			assertThat(notifier.sms(m.kind(Sms.Kind.REMINDER).dedupe("test:quota:1"))).isEqualTo(Notifier.Outcome.OVER_ALLOWANCE);
			assertThat(notifier.sms(m.kind(Sms.Kind.STAFF).dedupe("test:quota:2"))).isEqualTo(Notifier.Outcome.QUEUED);
			assertThat(notifier.sms(m.kind(Sms.Kind.TRANSACTIONAL).dedupe("test:quota:3"))).isEqualTo(Notifier.Outcome.QUEUED);
		}
		finally {
			jdbc.update("UPDATE plan SET sms_per_month = ? WHERE code = ?", before, planCode);
		}
	}

	@Test
	void lessonRemindersGoTwentyFourAndTwoHoursBeforeOnce() throws Exception {
		Instant now = Instant.now();
		String tomorrow = insertLesson(now.plus(Duration.ofHours(23)), now.minus(Duration.ofHours(5)));
		String soon = insertLesson(now.plus(Duration.ofMinutes(100)), now.minus(Duration.ofHours(5)));
		String justBooked = insertLesson(now.plus(Duration.ofHours(20)), now.minus(Duration.ofMinutes(10)));
		try {
			runJob("lesson-reminders");
			runJob("lesson-reminders");
			assertThat(count("event:" + tomorrow + ":24h")).isEqualTo(1);
			assertThat(count("event:" + soon + ":2h")).isEqualTo(1);
			assertThat(count("event:" + soon + ":24h")).isZero();
			assertThat(count("event:" + justBooked + ":24h")).isZero();
			String text = jdbc.queryForObject("SELECT JSON_UNQUOTE(JSON_EXTRACT(params, '$.text')) FROM notification_outbox WHERE dedupe_key = ?",
					String.class, "event:" + tomorrow + ":24h");
			assertThat(text).startsWith("Lanka Drive Academy: ").doesNotContain("{");
		}
		finally {
			jdbc.update("DELETE FROM calendar_event WHERE id IN (?, ?, ?)", UuidBytes.of(UUID.fromString(tomorrow)),
					UuidBytes.of(UUID.fromString(soon)), UuidBytes.of(UUID.fromString(justBooked)));
		}
	}

	@Test
	void licenceDeadlineAndOverdueRemindersFollowTheRulesAndGoOnce() throws Exception {
		String enrolmentId = walkIn("Deadline Learner", "077 000 0104");
		LocalDate today = LocalDate.now(COLOMBO);
		// Medical valid 6 months (rule library): expiring in about 10 days is in the 14-day step.
		// Expiry is computed like the job does (medical + 6 months), not assumed to be today + 10:
		// month arithmetic doesn't round-trip (2026-11-24 - 6m + 10d + 6m = 2026-12-03, not 12-04).
		LocalDate medical = today.minusMonths(6).plusDays(10);
		LocalDate expiry = medical.plusMonths(6);
		jdbc.update("UPDATE enrolment SET medical_date = ?, permit_date = NULL WHERE id = ?", Date.valueOf(medical),
				UuidBytes.of(UUID.fromString(enrolmentId)));
		jdbc.update("UPDATE instalment SET due_date = ? WHERE enrolment_id = ? AND label = 'Balance'", Date.valueOf(today.minusDays(2)),
				UuidBytes.of(UUID.fromString(enrolmentId)));
		runJob("deadline-reminders");
		runJob("deadline-reminders");
		runJob("overdue-reminders");
		runJob("overdue-reminders");
		String key = "deadline:" + enrolmentId + ":medical:" + expiry + ":14";
		assertThat(count(key)).isEqualTo(1);
		Integer overdue = jdbc.queryForObject("""
				SELECT COUNT(*) FROM notification_outbox WHERE phone = '+94770000104' AND template_key = 'payment.overdue.auto'""", Integer.class);
		assertThat(overdue).isEqualTo(1);
	}

	@Test
	void ownersAreAlertedBeforeVehicleDocumentsAndInstructorLicencesExpire() throws Exception {
		LocalDate today = LocalDate.now(COLOMBO);
		byte[] vitz = UuidBytes.of(Api.id("veh-01"));
		byte[] sunil = UuidBytes.of(Api.id("ins-01"));
		Date insurance = jdbc.queryForObject("SELECT expiry FROM vehicle_document WHERE vehicle_id = ? AND doc_type = 'insurance'", Date.class, vitz);
		Date licence = jdbc.queryForObject("SELECT licence_expiry FROM instructor WHERE id = ?", Date.class, sunil);
		try {
			jdbc.update("UPDATE vehicle_document SET expiry = ? WHERE vehicle_id = ? AND doc_type = 'insurance'", Date.valueOf(today.plusDays(3)), vitz);
			jdbc.update("UPDATE instructor SET licence_expiry = ? WHERE id = ?", Date.valueOf(today.minusDays(1)), sunil);
			runJob("vehicle-document-alerts");
			runJob("instructor-licence-alerts");
			runJob("vehicle-document-alerts");
			Integer doc = jdbc.queryForObject("""
					SELECT COUNT(*) FROM notification_outbox WHERE phone = '+94771000001' AND kind = 'staff' AND dedupe_key = ?""", Integer.class,
					"doc:" + Api.id("veh-01") + ":insurance:" + today.plusDays(3) + ":3:+94771000001");
			assertThat(doc).isEqualTo(1);
			String text = jdbc.queryForObject("SELECT JSON_UNQUOTE(JSON_EXTRACT(params, '$.text')) FROM notification_outbox WHERE dedupe_key = ?",
					String.class, "licence:" + Api.id("ins-01") + ":" + today.minusDays(1) + ":expired:+94771000001");
			assertThat(text).contains("Sunil Wickramaratne's instructor licence expired on");
		}
		finally {
			jdbc.update("UPDATE vehicle_document SET expiry = ? WHERE vehicle_id = ? AND doc_type = 'insurance'", insurance, vitz);
			jdbc.update("UPDATE instructor SET licence_expiry = ? WHERE id = ?", licence, sunil);
		}
	}

	@Test
	void theLocalInboxShowsWhatWouldHaveBeenSent() throws Exception {
		notifier.sms(Sms.to("+94770000105", "school.approved").param("school", "Inbox Test School").dedupe("test:inbox"));
		mvc.perform(get("/api/v1/dev/inbox").param("phone", "077 000 0105"))
			.andExpect(status().isOk())
			.andExpect(content().string(Matchers.containsString("Inbox Test School is approved")));
		mvc.perform(get("/api/v1/dev/jobs")).andExpect(jsonPath("$", Matchers.hasItems("lesson-reminders", "deadline-reminders",
				"overdue-reminders", "vehicle-document-alerts", "instructor-licence-alerts", "account-deletion")));
	}

	/* ------------------------------------------------------------------ */

	private void runJob(String name) throws Exception {
		mvc.perform(post("/api/v1/dev/jobs/" + name)).andExpect(status().isOk());
	}

	private int count(String dedupeKey) {
		Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE dedupe_key = ?", Integer.class, dedupeKey);
		return n == null ? 0 : n;
	}

	private String insertLesson(Instant start, Instant createdAt) {
		var id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO calendar_event (id, school_id, type, title, start_at, end_at, status, student_id, enrolment_id, instructor_id,
				    created_at, updated_at)
				VALUES (?, ?, 'lesson', 'Car lesson', ?, ?, 'scheduled', ?, ?, ?, ?, ?)""", UuidBytes.of(id), UuidBytes.of(LDA), Timestamp.from(start),
				Timestamp.from(start.plusSeconds(3600)), UuidBytes.of(Api.id("stu-01")), UuidBytes.of(Api.id("enr-01")),
				UuidBytes.of(Api.id("ins-02")), Timestamp.from(createdAt), Timestamp.from(createdAt));
		return id.toString();
	}

	private String walkIn(String name, String phone) throws Exception {
		var r = mvc.perform(api.signIn(Api.OWNER).auth(post("/api/v1/schools/" + LDA + "/enrolments")).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"%s","phone":"%s","packageId":"%s","deposit":5000,"method":"cash"}""".formatted(name, phone, Api.id("pkg-01-1"))))
			.andExpect(status().isCreated()).andReturn();
		return Api.read(r, "$.enrolmentId");
	}
}
