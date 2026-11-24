package lk.drivehub.enrolment.internal;

import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.learners.Learners;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.domain.Money;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.error.BusinessRuleException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@Tag(name = "School")
@RestController
class ReminderController {

	private final EnrolmentService enrolments;
	private final Learners learners;
	private final SchoolDirectory schools;
	private final Notifier sms;

	ReminderController(EnrolmentService enrolments, Learners learners, SchoolDirectory schools, Notifier sms) {
		this.enrolments = enrolments;
		this.learners = learners;
		this.schools = schools;
		this.sms = sms;
	}

	/** Student file "Send SMS": the balance if one is due, otherwise their next step. */
	@Operation(summary = "Send the student a reminder SMS (balance due, or their next step)")
	@PostMapping("/schools/{schoolId}/enrolments/{enrolmentId}/reminder")
	Sent remind(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID enrolmentId) {
		user.requireSchool(schoolId, Role.OFFICE);
		EnrolmentView e = enrolments.byId(enrolmentId).filter(x -> x.schoolId().equals(schoolId))
			.orElseThrow(() -> new NotFoundException("enrolment", enrolmentId));
		var student = learners.byId(e.studentId()).orElseThrow(() -> new NotFoundException("student", e.studentId()));
		var school = schools.byId(schoolId).orElseThrow();
		String phone = PhoneNumbers.normalizeMobile(student.phone())
			.orElseThrow(() -> new BusinessRuleException("no-mobile", "This student has no mobile number on file."));
		if (!learners.sharesWith(student.id(), schoolId)) {
			throw new BusinessRuleException("not-shared", "This student has stopped sharing their contact details with your school.");
		}
		Sms base = e.balance().signum() > 0 ? Sms.to(phone, "enrolment.reminder.balance").param("amount", e.balance())
				: Sms.to(phone, "enrolment.reminder.step").param("step", new Sms.Phrase("step." + e.stage())).param("phone", school.phone());
		var outcome = sms.sms(base.locale(student.language()).param("school", school.name()).school(schoolId).kind(Sms.Kind.SCHOOL));
		if (outcome == lk.drivehub.notifications.Notifier.Outcome.OVER_ALLOWANCE) {
			throw new BusinessRuleException("sms-allowance-used", "Your plan's SMS for this month are used up.");
		}
		return new Sent(1, student.phone());
	}

	record Sent(int sent, String phone) {
	}
}
