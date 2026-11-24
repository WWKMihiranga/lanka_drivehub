package lk.drivehub.instructors.internal;

import java.time.Clock;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import lk.drivehub.instructors.LeaveView;
import lk.drivehub.shared.error.BusinessRuleException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "School")
@RestController
class LeaveDecisionController {

	private final LeaveRepository leave;
	private final Clock clock;
	private final lk.drivehub.shared.audit.AuditTrail audit;

	LeaveDecisionController(LeaveRepository leave, Clock clock, lk.drivehub.shared.audit.AuditTrail audit) {
		this.audit = audit;
		this.leave = leave;
		this.clock = clock;
	}

	/** Approved leave blocks new bookings that day; lessons already booked stay for the office to move. */
	@Operation(summary = "Approve or decline an instructor's leave request")
	@PostMapping("/schools/{schoolId}/leave/{leaveId}/decision")
	@Transactional
	LeaveView decide(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID leaveId,
			@Valid @RequestBody Decision body) {
		user.requireSchool(schoolId, Role.OFFICE);
		Leave l = leave.findById(leaveId).filter(x -> x.schoolId().equals(schoolId))
			.orElseThrow(() -> new NotFoundException("leave", leaveId));
		if (!"requested".equals(l.status())) {
			throw new BusinessRuleException("leave-decided", "This request was already " + l.status() + ".");
		}
		l.decide(body.approve(), user.userId(), clock.instant());
		audit.record(body.approve() ? "leave.approve" : "leave.decline", "instructor_leave", leaveId, schoolId, java.util.Map.of());
		return l.toView();
	}

	record Decision(@NotNull Boolean approve) {
	}
}
