package lk.drivehub.scheduling.internal;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.instructors.InstructorDirectory;
import lk.drivehub.instructors.InstructorView;
import lk.drivehub.learners.Learners;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.jobs.JobRunner;
import lk.drivehub.shared.jobs.ScheduledJob;
import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.tenancy.SchoolDirectory;
import lk.drivehub.tenancy.SchoolView;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * "SMS reminders: 24 hours and 2 hours before each lesson" (student profile). Every 5 minutes:
 * <ul>
 * <li>24 h: lessons and DMT/NTMI appointments starting in (3 h, 24 h];</li>
 * <li>2 h: lessons starting in (0, 2 h].</li>
 * </ul>
 * Not sent for events booked in the last hour (the booking SMS just gave the time), cancelled
 * events, or students who turned SMS reminders off. Dedupe keys make each reminder go once.
 */
@Component
class LessonReminderJob implements ScheduledJob {

	private static final Duration DAY_AHEAD = Duration.ofHours(24);
	private static final Duration DAY_MIN = Duration.ofHours(3);
	private static final Duration SOON = Duration.ofHours(2);
	private static final Duration JUST_BOOKED = Duration.ofHours(1);

	private record Due(UUID id, UUID schoolId, String type, Instant start, UUID studentId, UUID instructorId, Instant createdAt) {
	}

	private final JdbcTemplate jdbc;
	private final Learners learners;
	private final InstructorDirectory instructors;
	private final SchoolDirectory schools;
	private final Notifier notifier;
	private final JobRunner runner;
	private final BusinessZone zone;

	LessonReminderJob(JdbcTemplate jdbc, Learners learners, InstructorDirectory instructors, SchoolDirectory schools, Notifier notifier,
			JobRunner runner, BusinessZone zone) {
		this.jdbc = jdbc;
		this.learners = learners;
		this.instructors = instructors;
		this.schools = schools;
		this.notifier = notifier;
		this.runner = runner;
		this.zone = zone;
	}

	@Override
	public String name() {
		return "lesson-reminders";
	}

	@Scheduled(cron = "0 */5 * * * *", zone = "${drivehub.zone}")
	void scheduled() {
		runner.run(this);
	}

	@Override
	public int run(Instant now) {
		List<Due> due = jdbc.query("""
				SELECT id, school_id, type, start_at, student_id, instructor_id, created_at FROM calendar_event
				WHERE status = 'scheduled' AND student_id IS NOT NULL AND type IN ('lesson', 'simulator', 'written', 'trial', 'medical')
				  AND start_at > ? AND start_at <= ?
				ORDER BY start_at""", (rs, i) -> new Due(UuidBytes.from(rs.getBytes(1)), UuidBytes.from(rs.getBytes(2)), rs.getString(3),
				rs.getTimestamp(4).toInstant(), UuidBytes.from(rs.getBytes(5)), UuidBytes.from(rs.getBytes(6)), rs.getTimestamp(7).toInstant()),
				Timestamp.from(now), Timestamp.from(now.plus(DAY_AHEAD)));
		Map<UUID, Optional<SchoolView>> schoolCache = new HashMap<>();
		int queued = 0;
		for (Due e : due) {
			if (e.createdAt().isAfter(now.minus(JUST_BOOKED)) && !e.createdAt().isAfter(now)) {
				continue;
			}
			boolean lesson = "lesson".equals(e.type()) || "simulator".equals(e.type());
			Duration left = Duration.between(now, e.start());
			String step = left.compareTo(SOON) <= 0 ? "2h" : left.compareTo(DAY_MIN) > 0 ? "24h" : null;
			if (step == null || ("2h".equals(step) && !lesson)) {
				continue;
			}
			SchoolView school = schoolCache.computeIfAbsent(e.schoolId(), schools::byId).orElse(null);
			if (school == null || !"active".equals(school.status())) {
				continue;
			}
			var student = learners.byId(e.studentId()).orElse(null);
			var phone = student == null ? Optional.<String>empty() : PhoneNumbers.normalizeMobile(student.phone());
			if (phone.isEmpty()) {
				continue;
			}
			Sms m;
			if (lesson) {
				String teacher = e.instructorId() == null ? "" : instructors.byId(e.instructorId()).map(InstructorView::name).orElse("");
				m = "2h".equals(step)
						? Sms.to(phone.get(), "lesson.reminder.2h").param("time", e.start().atZone(zone.id()).toLocalTime())
						: Sms.to(phone.get(), "lesson.reminder.24h").param("when", e.start())
							.param("cutoff", schools.settingsOf(e.schoolId()).cancelCutoffHours());
				m = m.param("instructor", teacher);
			}
			else {
				m = Sms.to(phone.get(), "exam.reminder").param("when", e.start()).param("exam", new Sms.Phrase("exam." + e.type()));
			}
			var outcome = notifier.sms(m.param("school", school.name()).locale(student.language()).school(e.schoolId()).user(student.userId())
				.kind(Sms.Kind.REMINDER).dedupe("event:" + e.id() + ":" + step));
			if (outcome == Notifier.Outcome.QUEUED) {
				queued++;
			}
		}
		return queued;
	}
}
