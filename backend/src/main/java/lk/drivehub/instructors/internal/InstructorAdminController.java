package lk.drivehub.instructors.internal;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.instructors.InstructorView;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "School")
@RestController
class InstructorAdminController {

	private final InstructorAdminService admin;

	InstructorAdminController(InstructorAdminService admin) {
		this.admin = admin;
	}

	@Operation(summary = "Add an instructor; with a mobile number they can sign in to the instructor app (owner only)")
	@PostMapping("/schools/{schoolId}/instructors")
	@ResponseStatus(HttpStatus.CREATED)
	InstructorView create(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @RequestBody InstructorBody body) {
		return admin.create(user, schoolId, body.details());
	}

	@Operation(summary = "Edit an instructor: licence, classes, languages, branch, phone (owner only)")
	@PutMapping("/schools/{schoolId}/instructors/{instructorId}")
	InstructorView edit(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID instructorId,
			@RequestBody InstructorBody body) {
		return admin.update(user, schoolId, instructorId, body.details());
	}

	/** Field names match the frontend's Instructor type. */
	record InstructorBody(UUID branchId, String name, String gender, String phone, String licenceNo, LocalDate licenceExpiry, Integer years,
			List<String> languages, List<VehicleClass> classes) {

		Instructor.Details details() {
			return new Instructor.Details(branchId, name, gender, phone, licenceNo, licenceExpiry, years == null ? 0 : years, languages, classes);
		}
	}
}
