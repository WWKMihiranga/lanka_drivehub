package lk.drivehub.fleet.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import lk.drivehub.fleet.Fleet;
import lk.drivehub.fleet.VehicleView;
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
 * Vehicle revenue licence, insurance and emission certificate expiry: SMS to the school's owners at
 * 30, 14 and 3 days before, and once when it has expired (the vehicle can't be booked then).
 * In English, as the school portal is.
 */
@Component
class VehicleDocumentAlerts implements ScheduledJob {

	static final int[] STEPS = { 30, 14, 3 };

	private final Fleet fleet;
	private final SchoolDirectory schools;
	private final Notifier notifier;
	private final JobRunner runner;
	private final BusinessZone zone;

	VehicleDocumentAlerts(Fleet fleet, SchoolDirectory schools, Notifier notifier, JobRunner runner, BusinessZone zone) {
		this.fleet = fleet;
		this.schools = schools;
		this.notifier = notifier;
		this.runner = runner;
		this.zone = zone;
	}

	@Override
	public String name() {
		return "vehicle-document-alerts";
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
			for (VehicleView v : fleet.ofSchool(school.id()).stream().filter(x -> !"retired".equals(x.status())).toList()) {
				String vehicle = v.reg() + " (" + v.model() + ")";
				queued += alert(owners, school, "alert.vehicle-document", v.revenueExpiry(), today, "doc:" + v.id() + ":revenue",
						m -> m.param("vehicle", vehicle).param("document", new Sms.Phrase("document.revenue")));
				queued += alert(owners, school, "alert.vehicle-document", v.insuranceExpiry(), today, "doc:" + v.id() + ":insurance",
						m -> m.param("vehicle", vehicle).param("document", new Sms.Phrase("document.insurance")));
				if (v.emissionExpiry() != null) {
					queued += alert(owners, school, "alert.vehicle-document", v.emissionExpiry(), today, "doc:" + v.id() + ":emission",
							m -> m.param("vehicle", vehicle).param("document", new Sms.Phrase("document.emission")));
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
