package lk.drivehub.enrolment.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.catalogue.PackageDirectory;
import lk.drivehub.catalogue.PackageView;
import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.enrolment.Enrolments;
import lk.drivehub.learners.Learners;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.platform.LicenceRules;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.jobs.JobRunner;
import lk.drivehub.shared.jobs.ScheduledJob;
import lk.drivehub.shared.jobs.Thresholds;
import lk.drivehub.tenancy.SchoolDirectory;
import lk.drivehub.tenancy.SchoolView;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Licence deadlines (the student journey's "key dates"): the medical certificate expiring before
 * the learner's permit is issued, and the permit expiring before the trial. SMS at 30, 14 and 3
 * days before, once per step, between 08:00 and 20:00 Colombo time. Validity comes from the
 * licence rule library, so an admin change moves these dates too.
 */
@Component
class DeadlineReminderJob implements ScheduledJob {

	static final int[] STEPS = { 30, 14, 3 };

	private final Enrolments enrolments;
	private final PackageDirectory packages;
	private final Learners learners;
	private final SchoolDirectory schools;
	private final LicenceRules rules;
	private final Notifier notifier;
	private final JobRunner runner;
	private final BusinessZone zone;

	DeadlineReminderJob(Enrolments enrolments, PackageDirectory packages, Learners learners, SchoolDirectory schools, LicenceRules rules,
			Notifier notifier, JobRunner runner, BusinessZone zone) {
		this.enrolments = enrolments;
		this.packages = packages;
		this.learners = learners;
		this.schools = schools;
		this.rules = rules;
		this.notifier = notifier;
		this.runner = runner;
		this.zone = zone;
	}

	@Override
	public String name() {
		return "deadline-reminders";
	}

	@Scheduled(cron = "0 5 8-20 * * *", zone = "${drivehub.zone}")
	void scheduled() {
		runner.run(this);
	}

	@Override
	public int run(Instant now) {
		LocalDate today = zone.dateOf(now);
		Map<UUID, Optional<SchoolView>> schoolCache = new HashMap<>();
		int queued = 0;
		for (EnrolmentView e : enrolments.all()) {
			if (!"active".equals(e.status()) || "licensed".equals(e.stage()) || e.medicalDate() == null) {
				continue;
			}
			SchoolView school = schoolCache.computeIfAbsent(e.schoolId(), schools::byId).orElse(null);
			if (school == null || !"active".equals(school.status())) {
				continue;
			}
			var cls = packages.byId(e.packageId()).map(PackageView::cls).orElse(null);
			String kind;
			LocalDate date;
			if (e.permitDate() == null) {
				kind = "medical";
				date = e.medicalDate().plusMonths(rules.intValue(LicenceRules.MEDICAL_VALID_MONTHS, e.schoolId(), cls, today));
			}
			else {
				kind = "permit";
				date = e.permitDate().plusMonths(rules.intValue(LicenceRules.PERMIT_VALID_MONTHS, e.schoolId(), cls, today));
			}
			long days = ChronoUnit.DAYS.between(today, date);
			var step = Thresholds.step(days, STEPS);
			if (step.isEmpty()) {
				continue;
			}
			var student = learners.byId(e.studentId()).orElse(null);
			var phone = student == null ? Optional.<String>empty() : PhoneNumbers.normalizeMobile(student.phone());
			if (phone.isEmpty()) {
				continue;
			}
			var outcome = notifier.sms(Sms.to(phone.get(), "deadline." + kind).locale(student.language()).param("school", school.name())
				.param("date", date).param("days", days).school(e.schoolId()).user(student.userId()).kind(Sms.Kind.REMINDER)
				.dedupe("deadline:" + e.id() + ":" + kind + ":" + date + ":" + step.getAsInt()));
			if (outcome == Notifier.Outcome.QUEUED) {
				queued++;
			}
		}
		return queued;
	}
}
