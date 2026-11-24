package lk.drivehub.billing.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import lk.drivehub.billing.PaymentRow;
import lk.drivehub.learners.Learners;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.jobs.JobRunner;
import lk.drivehub.shared.jobs.ScheduledJob;
import lk.drivehub.tenancy.SchoolDirectory;
import lk.drivehub.tenancy.SchoolView;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Overdue instalments. "Overdue" is never stored (an instalment is overdue once its due date has
 * passed in Colombo), so this job only reminds: one SMS the day after the due date and one a week
 * later, between 09:00 and 19:00. "Remind N overdue" on the payments page still works any time.
 */
@Component
class OverdueReminderJob implements ScheduledJob {

	private final BillingService billing;
	private final SchoolDirectory schools;
	private final Learners learners;
	private final Notifier notifier;
	private final JobRunner runner;
	private final BusinessZone zone;

	OverdueReminderJob(BillingService billing, SchoolDirectory schools, Learners learners, Notifier notifier, JobRunner runner,
			BusinessZone zone) {
		this.billing = billing;
		this.schools = schools;
		this.learners = learners;
		this.notifier = notifier;
		this.runner = runner;
		this.zone = zone;
	}

	@Override
	public String name() {
		return "overdue-reminders";
	}

	@Scheduled(cron = "0 10 9-19 * * *", zone = "${drivehub.zone}")
	void scheduled() {
		runner.run(this);
	}

	@Override
	public int run(Instant now) {
		LocalDate today = zone.dateOf(now);
		int queued = 0;
		for (SchoolView school : schools.activeSchools()) {
			for (PaymentRow r : billing.rowsForSchool(school.id())) {
				if (!"overdue".equals(r.status())) {
					continue;
				}
				LocalDate due = zone.dateOf(r.date());
				long late = ChronoUnit.DAYS.between(due, today);
				int step = late >= 7 ? 7 : 1;
				if (late >= 14) {
					continue; // two reminders are enough; the school follows up from the payments page
				}
				var student = learners.byId(r.studentId()).orElse(null);
				var phone = student == null ? Optional.<String>empty() : PhoneNumbers.normalizeMobile(student.phone());
				if (phone.isEmpty()) {
					continue;
				}
				var outcome = notifier.sms(Sms.to(phone.get(), "payment.overdue.auto").locale(student.language()).param("school", school.name())
					.param("label", r.label()).param("amount", r.amount()).param("due", due).school(school.id()).user(student.userId())
					.kind(Sms.Kind.REMINDER).dedupe("overdue:" + r.id() + ":" + step));
				if (outcome == Notifier.Outcome.QUEUED) {
					queued++;
				}
			}
		}
		return queued;
	}
}
