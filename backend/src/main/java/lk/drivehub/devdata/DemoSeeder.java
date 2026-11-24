package lk.drivehub.devdata;

import java.io.IOException;
import java.io.InputStream;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import lk.drivehub.shared.config.BusinessZone;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

/**
 * Loads the demo catalogue once, into an empty database. Day-relative values are computed from
 * "today" in Asia/Colombo the same way the frontend seed does: review dates, the pending school's
 * application date, and the one vehicle whose insurance is about to expire.
 * To reload: {@code docker compose down -v}, then start the app again.
 */
@Component
@ConditionalOnProperty(name = "drivehub.seed.enabled", havingValue = "true")
class DemoSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);
	static final String RESOURCE = "devdata/demo-catalogue.json";

	private final JdbcTemplate jdbc;
	private final TransactionTemplate tx;
	private final JsonMapper json;
	private final Clock clock;
	private final BusinessZone zone;

	private final DemoAccounts accounts;
	private final boolean resetOnStart;

	DemoSeeder(JdbcTemplate jdbc, TransactionTemplate tx, JsonMapper json, Clock clock, BusinessZone zone, DemoAccounts accounts,
			@org.springframework.beans.factory.annotation.Value("${drivehub.seed.reset-on-start:false}") boolean resetOnStart) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.json = json;
		this.clock = clock;
		this.zone = zone;
		this.accounts = accounts;
		this.resetOnStart = resetOnStart;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (resetOnStart) {
			tx.executeWithoutResult(status -> reset());
		}
		DemoCatalogue c = load();
		if (count("school") == 0) {
			tx.executeWithoutResult(status -> seed(c));
			log.info("Demo data: loaded {} schools, {} branches, {} instructors, {} vehicles, {} packages, {} reviews", c.schools().size(),
					c.branches().size(), c.instructors().size(), c.vehicles().size(), c.packages().size(), c.reviews().size());
		}
		if (count("student") == 0) {
			LocalDate today = zone.dateOf(clock.instant());
			var people = new DemoGenerator(c, zone.id()).generate(today);
			tx.executeWithoutResult(status -> {
				seedPeople(people);
				seedAvailability(c);
				accounts.seed(people);
			});
			log.info("Demo data: generated {} students, {} enrolments, {} calendar events and {} payments for {}", people.students().size(),
					people.enrolments().size(), people.events().size(), people.payments().size(), today);
		}
	}

	private int count(String table) {
		Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
		return n == null ? 0 : n;
	}

	/** Deletes all business data (keeps plans, licence rules and towns) so the next start re-seeds for today. */
	void reset() {
		jdbc.execute("SET FOREIGN_KEY_CHECKS = 0");
		try {
			for (String t : RESET_TABLES) {
				jdbc.execute("DELETE FROM " + t);
			}
			jdbc.execute("DELETE FROM licence_rule WHERE school_id IS NOT NULL");
		}
		finally {
			jdbc.execute("SET FOREIGN_KEY_CHECKS = 1");
		}
		log.info("Demo data: cleared (drivehub.seed.reset-on-start=true)");
	}

	static final List<String> RESET_TABLES = List.of("payment_allocation", "payment", "instalment", "gateway_notification",
			"lesson_note", "lesson_skill_rating", "event_focus", "event_attendee", "calendar_event", "stage_transition", "enrolment_skill",
			"review", "enrolment", "consent", "data_request", "guardian", "membership", "refresh_token", "otp_challenge", "notification_pref",
			"notification_outbox", "notice", "idempotency_key", "student", "staff_member", "instructor_leave", "instructor_availability",
			"instructor_class", "instructor_language", "instructor", "vehicle_document", "vehicle", "training_package", "school_settings",
			"school_photo", "school_class", "school_language", "branch", "school", "sales_lead", "user_account",
			"event_publication", "event_publication_archive", "audit_log");

	DemoCatalogue load() {
		try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
			return json.readValue(in, DemoCatalogue.class);
		}
		catch (IOException e) {
			throw new IllegalStateException("Cannot read " + RESOURCE, e);
		}
	}

	void seed(DemoCatalogue c) {
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		LocalDate today = zone.dateOf(now);
		// Featured order = created_at order, so space rows a minute apart in file order.
		Instant base = now.minus(365, ChronoUnit.DAYS);

		for (int i = 0; i < c.schools().size(); i++) {
			var s = c.schools().get(i);
			UUID id = DemoIds.of(s.id());
			Instant created = base.plus(i, ChronoUnit.MINUTES);
			boolean pending = "pending".equals(s.status());
			Instant applied = pending ? startOf(today.minusDays(2)) : created;
			Instant approved = pending ? null : approvedAt(i, today, now);
			jdbc.update("""
					INSERT INTO school (id, slug, name, tagline, about, town, district, dmt_reg, verified, status, rating, review_count,
					    pass_rate, years_active, female_instructors, phone, monogram, hue, plan_id, applied_at, approved_at,
					    created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, (SELECT id FROM plan WHERE code = ?), ?, ?, ?, ?)""",
					bin(id), s.slug(), s.name(), s.tagline(), s.about(), s.town(), s.district(), s.dmtReg(), s.verified(), s.status(),
					s.rating(), s.reviewCount(), s.passRate(), s.yearsActive(), s.femaleInstructors(), s.phone(), s.monogram(), s.hue(),
					s.plan(), ts(applied), approved == null ? null : ts(approved), ts(created), ts(created));
			insertOrdered("school_language", "school_id", "locale", id, s.languages());
			insertOrdered("school_class", "school_id", "cls", id, s.classes());
			for (int p = 0; p < s.photos().size(); p++) {
				jdbc.update("INSERT INTO school_photo (school_id, sort, photo_key) VALUES (?, ?, ?)", bin(id), p, s.photos().get(p));
			}
			jdbc.update("INSERT INTO school_settings (school_id, created_at, updated_at) VALUES (?, ?, ?)", bin(id), ts(created),
					ts(created));
		}

		for (int i = 0; i < c.branches().size(); i++) {
			var b = c.branches().get(i);
			Instant created = base.plus(i, ChronoUnit.MINUTES);
			jdbc.update("""
					INSERT INTO branch (id, school_id, name, address, town, lat, lon, hours, created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", bin(DemoIds.of(b.id())), bin(DemoIds.of(b.schoolId())), b.name(),
					b.address(), b.town(), b.lat(), b.lon(), b.hours(), ts(created), ts(created));
		}

		for (int i = 0; i < c.instructors().size(); i++) {
			var x = c.instructors().get(i);
			UUID id = DemoIds.of(x.id());
			Instant created = base.plus(i, ChronoUnit.MINUTES);
			jdbc.update("""
					INSERT INTO instructor (id, school_id, branch_id, name, gender, licence_no, licence_expiry, rating, years,
					    created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", bin(id), bin(DemoIds.of(x.schoolId())), bin(DemoIds.of(x.branchId())),
					x.name(), x.gender(), x.licenceNo(), x.licenceExpiry(), x.rating(), x.years(), ts(created), ts(created));
			insertOrdered("instructor_language", "instructor_id", "locale", id, x.languages());
			insertOrdered("instructor_class", "instructor_id", "cls", id, x.classes());
		}

		for (int i = 0; i < c.vehicles().size(); i++) {
			var v = c.vehicles().get(i);
			UUID id = DemoIds.of(v.id());
			Instant created = base.plus(i, ChronoUnit.MINUTES);
			jdbc.update("""
					INSERT INTO vehicle (id, school_id, branch_id, reg, model, cls, transmission, status, created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", bin(id), bin(DemoIds.of(v.schoolId())), bin(DemoIds.of(v.branchId())),
					v.reg(), v.model(), v.cls(), v.transmission(), v.status(), ts(created), ts(created));
			// Frontend seed: veh-03's insurance always expires 19 days from today (dashboard alert demo).
			LocalDate insurance = "veh-03".equals(v.id()) ? today.plusDays(19) : v.insuranceExpiry();
			insertDocument(id, "revenue", v.revenueExpiry(), now);
			insertDocument(id, "insurance", insurance, now);
			insertDocument(id, "emission", v.emissionExpiry(), now);
		}

		for (var p : c.packages()) {
			Instant created = base.plus(p.sort(), ChronoUnit.MINUTES);
			jdbc.update("""
					INSERT INTO training_package (id, school_id, cls, name, transmission, lessons, theory_hours, duration_weeks, price,
					    instalments, trial_vehicle, popular, visible, sort, created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, TRUE, ?, ?, ?)""", bin(DemoIds.of(p.id())), bin(DemoIds.of(p.schoolId())),
					p.cls(), p.name(), p.transmission(), p.lessons(), p.theoryHours(), p.durationWeeks(), p.price(), p.instalments(),
					p.trialVehicle(), Boolean.TRUE.equals(p.popular()), p.sort(), ts(created), ts(created));
		}

		// Imported reviews: the demo has no enrolments yet (they arrive with the enrolment phase).
		for (var r : c.reviews()) {
			Instant date = startOf(today.minusDays(r.daysAgo()));
			jdbc.update("""
					INSERT INTO review (id, school_id, enrolment_id, source, author, town, rating, body, cls, status, created_at,
					    updated_at)
					VALUES (?, ?, NULL, 'imported', ?, ?, ?, ?, ?, 'published', ?, ?)""", bin(DemoIds.of(r.id())),
					bin(DemoIds.of(r.schoolId())), r.author(), r.town(), r.rating(), r.text(), r.cls(), ts(date), ts(date));
		}
	}

	/** Students, enrolments, lessons and payments from {@link DemoGenerator} (day-relative, like the browser demo). */
	void seedPeople(DemoGenerator.Result g) {
		for (var s : g.students()) {
			Instant created = clock.instant().truncatedTo(ChronoUnit.MICROS);
			jdbc.update("""
					INSERT INTO student (id, name, nic_masked, dob, phone, email, language, gender, town, created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", bin(DemoIds.of(s.id())), s.name(), s.nic(), s.dob(), e164(s.phone()), s.email(),
					s.language(), s.gender(), s.town(), ts(created), ts(created));
			if (s.guardian() != null) {
				jdbc.update("""
						INSERT INTO guardian (student_id, name, phone, relation, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)""",
						bin(DemoIds.of(s.id())), s.guardian().name(), e164(s.guardian().phone()), s.guardian().relation(), ts(created), ts(created));
			}
		}
		for (var e : g.enrolments()) {
			UUID id = DemoIds.of(e.id);
			jdbc.update("""
					INSERT INTO enrolment (id, student_id, school_id, package_id, instructor_id, branch_id, instructor_preference, status, stage,
					    channel, medical_date, written_date, written_result, written_attempts, permit_date, trial_date, trial_attempts,
					    licensed_date, total, paid, lessons_total, created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?, 'any', ?, ?, 'desk', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", bin(id), bin(DemoIds.of(e.studentId)),
					bin(DemoIds.of(e.schoolId)), bin(DemoIds.of(e.packageId)), bin(DemoIds.of(e.instructorId)), bin(DemoIds.of(e.branchId)),
					e.status, e.stage, e.medicalDate, e.writtenDate, e.writtenResult, e.writtenAttempts, e.permitDate, e.trialDate, e.trialAttempts,
					e.licensedDate, e.total, e.paid, e.lessonsTotal, ts(e.createdAt), ts(e.createdAt));
			for (var sk : e.skills.entrySet()) {
				jdbc.update("INSERT INTO enrolment_skill (enrolment_id, skill_key, score) VALUES (?, ?, ?)", bin(id), sk.getKey(), sk.getValue());
			}
			jdbc.update("INSERT INTO consent (id, student_id, school_id, granted_at) VALUES (?, ?, ?, ?)",
					bin(DemoIds.of("consent-" + e.id)), bin(DemoIds.of(e.studentId)), bin(DemoIds.of(e.schoolId)), ts(e.createdAt));
		}
		Instant seededAt = clock.instant();
		for (var ev : g.events()) {
			UUID id = DemoIds.of(ev.id());
			// Booked three days ahead, and never "in the future" (the reminder job skips lessons booked in the last hour).
			Instant booked = ev.start().minus(3, ChronoUnit.DAYS);
			if (booked.isAfter(seededAt)) {
				booked = seededAt.minus(1, ChronoUnit.DAYS);
			}
			jdbc.update("""
					INSERT INTO calendar_event (id, school_id, type, title, start_at, end_at, status, student_id, enrolment_id, instructor_id,
					    vehicle_id, branch_id, pickup, capacity, note, created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", bin(id), bin(DemoIds.of(ev.schoolId())), ev.type(), ev.title(),
					ts(ev.start()), ts(ev.end()), ev.status(), demo(ev.studentId()), demo(ev.enrolmentId()), demo(ev.instructorId()),
					demo(ev.vehicleId()), demo(ev.branchId()), ev.pickup(), ev.capacity(), ev.note(), ts(booked), ts(booked));
			if (ev.attendees() != null) {
				for (String a : new java.util.LinkedHashSet<>(ev.attendees())) {
					jdbc.update("INSERT INTO event_attendee (event_id, student_id) VALUES (?, ?)", bin(id), bin(DemoIds.of(a)));
				}
			}
			if (ev.focus() != null) {
				for (int i = 0; i < ev.focus().size(); i++) {
					jdbc.update("INSERT INTO event_focus (event_id, skill_key, sort) VALUES (?, ?, ?)", bin(id), ev.focus().get(i), i);
				}
			}
		}
		// Each demo payment row becomes an instalment; paid ones also get the payment that settled it.
		for (var p : g.payments()) {
			UUID instalment = DemoIds.of("inst-" + p.id());
			LocalDate due = p.date().atZone(zone.id()).toLocalDate();
			boolean paid = "paid".equals(p.status());
			jdbc.update("""
					INSERT INTO instalment (id, enrolment_id, school_id, student_id, label, amount, due_date, status, created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", bin(instalment), bin(DemoIds.of(p.enrolmentId())), bin(DemoIds.of(p.schoolId())),
					bin(DemoIds.of(p.studentId())), p.label(), p.amount(), due, paid ? "paid" : "due", ts(p.date()), ts(p.date()));
			if (paid) {
				UUID payment = DemoIds.of(p.id());
				jdbc.update("""
						INSERT INTO payment (id, enrolment_id, school_id, student_id, amount, method, status, ref, label, paid_at, created_at,
						    updated_at)
						VALUES (?, ?, ?, ?, ?, ?, 'paid', ?, ?, ?, ?, ?)""", bin(payment), bin(DemoIds.of(p.enrolmentId())),
						bin(DemoIds.of(p.schoolId())), bin(DemoIds.of(p.studentId())), p.amount(), p.method(), p.ref(), p.label(), ts(p.date()),
						ts(p.date()), ts(p.date()));
				jdbc.update("INSERT INTO payment_allocation (payment_id, instalment_id, amount) VALUES (?, ?, ?)", bin(payment), bin(instalment),
						p.amount());
			}
		}
	}

	/** Every demo instructor works Monday to Saturday, 6 am to 7 pm (all four day parts open). */
	void seedAvailability(DemoCatalogue c) {
		for (var i : c.instructors()) {
			for (int day = 1; day <= 6; day++) {
				for (var slot : lk.drivehub.instructors.WeeklyGrid.SLOTS) {
					jdbc.update("INSERT INTO instructor_availability (id, instructor_id, weekday, start_time, end_time) VALUES (?, ?, ?, ?, ?)",
							bin(UUID.randomUUID()), bin(DemoIds.of(i.id())), day, slot.start(), slot.end());
				}
			}
		}
	}

	private static byte[] demo(String demoId) {
		return demoId == null ? null : bin(DemoIds.of(demoId));
	}

	static String e164(String display) {
		return lk.drivehub.shared.domain.PhoneNumbers.normalizeMobile(display)
			.orElseThrow(() -> new IllegalStateException("Not a mobile number: " + display));
	}

	private void insertOrdered(String table, String ownerColumn, String valueColumn, UUID owner, List<String> values) {
		for (int i = 0; i < values.size(); i++) {
			jdbc.update("INSERT INTO " + table + " (" + ownerColumn + ", " + valueColumn + ", sort) VALUES (?, ?, ?)", bin(owner),
					values.get(i), i);
		}
	}

	private void insertDocument(UUID vehicle, String type, LocalDate expiry, Instant now) {
		jdbc.update("INSERT INTO vehicle_document (vehicle_id, doc_type, expiry, updated_at) VALUES (?, ?, ?, ?)", bin(vehicle), type,
				expiry, ts(now));
	}

	/**
	 * When each demo school went live, so the admin "Live schools" chart and its "this month" change
	 * look like the browser demo (1, 2, 3, 4, 6, 7 over six months): schools 1 to 4 one per month
	 * from five months ago, schools 5 and 6 last month, school 7 this month.
	 */
	static final int[] APPROVED_MONTHS_AGO = { 5, 4, 3, 2, 1, 1, 0 };

	private Instant approvedAt(int index, LocalDate today, Instant now) {
		int monthsAgo = index < APPROVED_MONTHS_AGO.length ? APPROVED_MONTHS_AGO[index] : 6;
		LocalDate day = today.withDayOfMonth(1).minusMonths(monthsAgo).plusDays(2L + index);
		Instant t = startOf(day).plus(10, ChronoUnit.HOURS);
		return t.isAfter(now) ? startOf(today.withDayOfMonth(1)) : t;
	}

	private Instant startOf(LocalDate day) {
		return day.atStartOfDay(zone.id()).toInstant();
	}

	private static Timestamp ts(Instant i) {
		return i == null ? null : Timestamp.from(i);
	}

	static byte[] bin(UUID id) {
		return lk.drivehub.shared.persistence.UuidBytes.of(id);
	}
}
