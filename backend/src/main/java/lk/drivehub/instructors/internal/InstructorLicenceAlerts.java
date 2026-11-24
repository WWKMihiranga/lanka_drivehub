package lk.drivehub.instructors.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import lk.drivehub.instructors.InstructorDirectory;
import lk.drivehub.instructors.InstructorView;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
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
 * Driving instructor licence expiry: SMS to the school's owners at 30, 14 and 3 days before, and
 * once when it has expired (lessons with that instructor can't be booked then).
 */
@Component
class InstructorLicenceAlerts implements ScheduledJob {

	static final int[] STEPS = { 30, 14, 3 };

	private final InstructorDirectory instructors;
	private final SchoolDirectory schools;
	private final Notifier notifier;
	private final JobRunner runner;
	private final BusinessZone zone;

	InstructorLicenceAlerts(InstructorDirectory instructors, SchoolDirectory schools, Notifier notifier, JobRunner runner, BusinessZone zone) {
		this.instructors = instructors;
		this.schools = schools;
		this.notifier = notifier;
		this.runner = runner;
		this.zone = zone;
	}

	@Override
	public String name() {
		return "instructor-licence-alerts";
	}

	@Scheduled(cron = "0 30 7-20 * * *", zone = "${drivehub.zone}")
	void scheduled() {
		runner.run(this);
	}

	@Override
	public int run(Instant now) {
		LocalDate today = zone.dateOf(now);
		int queued = 0;
		for (SchoolView school : schools.activeSchools()) {
			List<String> owners = schools.staffOf(school.id()).stream().filter(s -> "owner".equals(s.role()))
				.flatMap(s -> PhoneNumbers.normalizeMobile(s.phone()).stream()).distinct().toList();
			if (owners.isEmpty()) {
				continue;
			}
			for (InstructorView i : instructors.ofSchool(school.id())) {
				if (i.licenceExpiry() != null) {
					queued += alert(owners, school, "alert.instructor-licence", i.licenceExpiry(), today, "licence:" + i.id(),
							m -> m.param("instructor", i.name()));
				}
			}
		}
		return queued;
	}

	/** Queues one alert per owner; the step (30/14/3 days, or "expired") makes it go once per expiry date. */
	private int alert(List<String> owners, SchoolView school, String template, LocalDate expiry, LocalDate today, String key,
			java.util.function.UnaryOperator<Sms> params) {
		long days = ChronoUnit.DAYS.between(today, expiry);
		String step;
		if (days < 0) {
			if (days < -30) {
				return 0; // long expired: the dashboard shows it; no more SMS
			}
			step = "expired";
			template = template + ".expired";
		}
		else {
			var s = Thresholds.step(days, STEPS);
			if (s.isEmpty()) {
				return 0;
			}
			step = String.valueOf(s.getAsInt());
		}
		int n = 0;
		for (String phone : owners) {
			Sms m = params.apply(Sms.to(phone, template)).param("school", school.name()).param("date", expiry).param("days", days)
				.school(school.id()).kind(Sms.Kind.STAFF).dedupe(key + ":" + expiry + ":" + step + ":" + phone);
			if (notifier.sms(m) == Notifier.Outcome.QUEUED) {
				n++;
			}
		}
		return n;
	}
}
