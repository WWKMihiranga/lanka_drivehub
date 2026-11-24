package lk.drivehub.portal.internal;

import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.tenancy.SchoolDirectory;
import lk.drivehub.tenancy.SchoolView;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin approval workflow: approve or reject an application, suspend or re-activate a school.
 * Each decision is audited and the school's owner is told by SMS (owner's mobile, else the
 * school's number if it is a mobile).
 */
@Tag(name = "Admin")
@RestController
class SchoolApprovalController {

	private final SchoolDirectory schools;
	private final Notifier notifier;
	private final AuditTrail audit;
	private final org.springframework.context.ApplicationEventPublisher events;

	SchoolApprovalController(SchoolDirectory schools, Notifier notifier, AuditTrail audit,
			org.springframework.context.ApplicationEventPublisher events) {
		this.events = events;
		this.schools = schools;
		this.notifier = notifier;
		this.audit = audit;
	}

	@Operation(summary = "Approve (active), reject, suspend or re-activate a school")
	@PostMapping("/admin/schools/{schoolId}/status")
	@Transactional
	ResponseEntity<Void> status(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @Valid @RequestBody Status body) {
		user.requireAdmin();
		String to = body.status();
		String from = schools.setStatus(schoolId, to);
		if (!from.equals(to)) {
			SchoolView school = schools.byId(schoolId).orElseThrow(() -> new NotFoundException("school", schoolId));
			audit.record("school.status", "school", schoolId, schoolId, Map.of("from", from, "to", to));
			if ("active".equals(to)) {
				// The applicant's owners can sign in from now on (idempotent if they already could).
				schools.staffOf(schoolId).stream().filter(s -> "owner".equals(s.role()))
					.forEach(s -> PhoneNumbers.normalizeMobile(s.phone()).ifPresent(phone -> events.publishEvent(
							lk.drivehub.shared.security.SchoolAccessChanged.grant(schoolId, lk.drivehub.shared.security.Role.SCHOOL_OWNER, phone, s.name(), null))));
			}
			String template = switch (to) {
				case "active" -> "suspended".equals(from) ? "school.reactivated" : "school.approved";
				case "rejected" -> "school.rejected";
				case "suspended" -> "school.suspended";
				default -> null;
			};
			if (template != null) {
				ownerPhone(school).ifPresent(phone -> notifier.sms(Sms.to(phone, template).param("school", school.name()).school(schoolId)));
			}
		}
		return ResponseEntity.noContent().build();
	}

	private java.util.Optional<String> ownerPhone(SchoolView school) {
		return schools.staffOf(school.id()).stream().filter(s -> "owner".equals(s.role()))
			.flatMap(s -> PhoneNumbers.normalizeMobile(s.phone()).stream()).findFirst()
			.or(() -> PhoneNumbers.normalizeMobile(school.phone()));
	}

	record Status(@NotBlank String status) {
	}
}
