package lk.drivehub.portal.internal;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.enrolment.Enrolments;
import lk.drivehub.learners.Learners;
import lk.drivehub.learners.StudentChanges;
import lk.drivehub.learners.StudentRecord;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.error.ForbiddenException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Student file "Edit details": the office corrects a typo in a name, NIC, date of birth, phone or
 * guardian. Only for its own students, and only while the student shares their details with the
 * school. Lives in portal because the check needs enrolment, which already depends on learners.
 */
@Tag(name = "School")
@RestController
class StudentEditController {

	private final Learners learners;
	private final Enrolments enrolments;
	private final AuditTrail audit;

	StudentEditController(Learners learners, Enrolments enrolments, AuditTrail audit) {
		this.learners = learners;
		this.enrolments = enrolments;
		this.audit = audit;
	}

	@Operation(summary = "Correct a student's details (school office; needs the student's consent to share)")
	@PutMapping("/schools/{schoolId}/students/{studentId}")
	@Transactional
	StudentRecord update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID studentId,
			@RequestBody Details b) {
		user.requireSchool(schoolId, Role.OFFICE);
		if (enrolments.ofStudent(studentId).stream().noneMatch(e -> e.schoolId().equals(schoolId))) {
			throw new NotFoundException("student", studentId);
		}
		if (!learners.sharesWith(studentId, schoolId)) {
			throw new ForbiddenException("This student doesn't share their details with your school.");
		}
		var guardian = b.guardianName() == null && b.guardianPhone() == null ? null
				: new StudentRecord.GuardianRecord(b.guardianName(), b.guardianPhone(), b.guardianRelation());
		StudentRecord r = learners.update(studentId, new StudentChanges(b.name(), b.nic(), b.dob(), b.phone(), b.language(), b.gender(), b.town(),
				guardian, Boolean.TRUE.equals(b.removeGuardian())));
		audit.record("student.update", "student", studentId, schoolId, Map.of());
		return r;
	}

	record Details(String name, String nic, LocalDate dob, String phone, String language, String gender, String town, String guardianName,
			String guardianPhone, String guardianRelation, Boolean removeGuardian) {
	}
}
