package lk.drivehub.portal.internal;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.enrolment.Enrolments;
import lk.drivehub.instructors.InstructorDirectory;
import lk.drivehub.scheduling.Calendar;
import lk.drivehub.shared.error.BusinessRuleException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Instructors page "Remove from roster" and Vehicles page "Retire". Lives in portal because the
 * checks need scheduling and enrolment, which already depend on instructors and fleet (calling them
 * from there would be a module cycle).
 */
@Tag(name = "School")
@RestController
class RosterController {

	private final InstructorDirectory instructors;
	private final Calendar calendar;
	private final Enrolments enrolments;
	private final Clock clock;
	private final lk.drivehub.fleet.Fleet fleet;

	RosterController(InstructorDirectory instructors, Calendar calendar, Enrolments enrolments, Clock clock, lk.drivehub.fleet.Fleet fleet) {
		this.fleet = fleet;
		this.instructors = instructors;
		this.calendar = calendar;
		this.enrolments = enrolments;
		this.clock = clock;
	}

	@Operation(summary = "Remove an instructor from the roster once they have no upcoming lessons or students (owner only)")
	@DeleteMapping("/schools/{schoolId}/instructors/{instructorId}")
	@Transactional
	ResponseEntity<Void> remove(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID instructorId) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		instructors.byId(instructorId).filter(i -> i.schoolId().equals(schoolId) && i.active())
			.orElseThrow(() -> new NotFoundException("instructor", instructorId));
		var now = clock.instant();
		long lessons = calendar.ofInstructor(instructorId, now, now.plus(Duration.ofDays(400))).stream()
			.filter(e -> "scheduled".equals(e.status())).count();
		long students = enrolments.ofInstructor(instructorId).stream().filter(e -> Set.of("active", "pending").contains(e.status())).count();
		if (lessons > 0 || students > 0) {
			throw new BusinessRuleException("instructor-in-use",
					"Move their " + students + " student" + (students == 1 ? "" : "s") + " to another instructor and their " + lessons + " upcoming lesson"
							+ (lessons == 1 ? "" : "s") + " first.",
					Map.of("students", students, "lessons", lessons));
		}
		instructors.deactivate(schoolId, instructorId);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "Retire a vehicle once it has no upcoming lessons; it leaves the fleet for good (school office)")
	@DeleteMapping("/schools/{schoolId}/vehicles/{vehicleId}")
	@Transactional
	ResponseEntity<Void> retire(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID vehicleId) {
		user.requireSchool(schoolId, Role.OFFICE);
		fleet.byId(vehicleId).filter(v -> v.schoolId().equals(schoolId)).orElseThrow(() -> new NotFoundException("vehicle", vehicleId));
		var now = clock.instant();
		long lessons = calendar.ofSchool(schoolId, now, now.plus(Duration.ofDays(400))).stream()
			.filter(e -> vehicleId.equals(e.vehicleId()) && "scheduled".equals(e.status())).count();
		if (lessons > 0) {
			throw new BusinessRuleException("vehicle-in-use", "Move its " + lessons + " upcoming lesson" + (lessons == 1 ? "" : "s") + " to another vehicle first.",
					Map.of("lessons", lessons));
		}
		fleet.retire(schoolId, vehicleId);
		return ResponseEntity.noContent().build();
	}
}
