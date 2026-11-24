package lk.drivehub.billing.internal;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.billing.PaymentRow;
import lk.drivehub.learners.Learners;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.Money;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "School")
@RestController
class OverdueReminderController {

	private final BillingService billing;
	private final Learners learners;
	private final SchoolDirectory schools;
	private final Notifier sms;
	private final BusinessZone zone;
	private final Clock clock;

	OverdueReminderController(BillingService billing, Learners learners, SchoolDirectory schools, Notifier sms, BusinessZone zone,
			Clock clock) {
		this.billing = billing;
		this.learners = learners;
		this.schools = schools;
		this.sms = sms;
		this.zone = zone;
		this.clock = clock;
	}

	/** Payments page "Remind N overdue": one SMS per student, with their total overdue amount. */
	@Operation(summary = "SMS every student with an overdue instalment")
	@PostMapping("/schools/{schoolId}/payments/reminders")
	Sent remind(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId) {
		user.requireSchool(schoolId, Role.OFFICE);
		String school = schools.byId(schoolId).map(s -> s.name()).orElse("Your driving school");
		Map<UUID, BigDecimal> overdue = new LinkedHashMap<>();
		for (PaymentRow r : billing.rowsForSchool(schoolId)) {
			if ("overdue".equals(r.status())) {
				overdue.merge(r.studentId(), r.amount(), BigDecimal::add);
			}
		}
		int sent = 0;
		LocalDate today = zone.dateOf(clock.instant());
		for (var entry : overdue.entrySet()) {
			var student = learners.byId(entry.getKey()).orElse(null);
			if (student == null) {
				continue;
			}
			var phone = PhoneNumbers.normalizeMobile(student.phone());
			if (phone.isEmpty()) {
				continue;
			}
			var outcome = sms.sms(Sms.to(phone.get(), "payment.overdue").locale(student.language()).param("school", school)
				.param("amount", entry.getValue()).school(schoolId).kind(Sms.Kind.SCHOOL).user(student.userId())
				.dedupe("overdue-manual:" + student.id() + ":" + today));
			if (outcome == Notifier.Outcome.QUEUED) {
				sent++;
			}
		}
		return new Sent(sent);
	}

	record Sent(int sent) {
	}
}
