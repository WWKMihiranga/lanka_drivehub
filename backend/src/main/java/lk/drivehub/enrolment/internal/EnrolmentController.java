package lk.drivehub.enrolment.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class EnrolmentController {

	private final EnrolmentService service;

	EnrolmentController(EnrolmentService service) {
		this.service = service;
	}

	@Tag(name = "Student")
	@Operation(summary = "Enrol online (after verifying my phone); returns the deposit checkout")
	@PostMapping("/me/enrolments")
	@ResponseStatus(HttpStatus.CREATED)
	EnrolmentService.Started enrolOnline(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody OnlineBody b) {
		return service.enrolOnline(user, new EnrolmentService.OnlineEnrolment(b.schoolSlug(), b.packageId(), b.name(), b.nic(), b.dob(),
				b.language(), b.instructorPreference(), b.town(), b.guardianName(), b.guardianPhone(), b.consent()));
	}

	@Tag(name = "School")
	@Operation(summary = "Enrol a walk-in student at the front desk")
	@PostMapping("/schools/{schoolId}/enrolments")
	@ResponseStatus(HttpStatus.CREATED)
	EnrolmentService.Started walkIn(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @Valid @RequestBody WalkInBody b) {
		return service.enrolWalkIn(user, schoolId,
				new EnrolmentService.WalkIn(b.name(), b.phone(), b.nic(), b.dob(), b.packageId(), b.deposit(), b.method()));
	}

	@Tag(name = "School")
	@Operation(summary = "Record the next licence stage (medical done, written pass, start training, move to trial, licensed)")
	@PostMapping("/schools/{schoolId}/enrolments/{enrolmentId}/stage")
	EnrolmentView stage(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID enrolmentId,
			@Valid @RequestBody StageBody b) {
		return service.advanceStage(user, schoolId, enrolmentId, b.to());
	}

	@Tag(name = "School")
	@Operation(summary = "Change the instructor new lessons are booked with")
	@PutMapping("/schools/{schoolId}/enrolments/{enrolmentId}/instructor")
	EnrolmentView instructor(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID enrolmentId,
			@RequestBody InstructorBody b) {
		return service.changeInstructor(user, schoolId, enrolmentId, b.instructorId());
	}

	@Tag(name = "School")
	@Operation(summary = "Move the student to another package; the balance is recalculated")
	@PutMapping("/schools/{schoolId}/enrolments/{enrolmentId}/package")
	EnrolmentView pkg(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID enrolmentId,
			@RequestBody PackageBody b) {
		return service.changePackage(user, schoolId, enrolmentId, b.packageId());
	}

	@Tag(name = "School")
	@Operation(summary = "Cancel an enrolment: nothing more is owed and upcoming lessons are cancelled")
	@PostMapping("/schools/{schoolId}/enrolments/{enrolmentId}/cancel")
	EnrolmentView cancel(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID enrolmentId,
			@RequestBody CancelBody b) {
		return service.cancel(user, schoolId, enrolmentId, b.reason());
	}

	@Tag(name = "School")
	@Operation(summary = "Record a DMT written test or trial result (pass moves the stage on, fail counts the attempt)")
	@PostMapping("/schools/{schoolId}/enrolments/{enrolmentId}/result")
	EnrolmentView result(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID enrolmentId,
			@RequestBody ResultBody b) {
		return service.result(user, schoolId, enrolmentId, b.test(), Boolean.TRUE.equals(b.passed()));
	}

	record ResultBody(String test, Boolean passed) {
	}

	record InstructorBody(UUID instructorId) {
	}

	record PackageBody(UUID packageId) {
	}

	record CancelBody(String reason) {
	}

	record OnlineBody(@NotBlank String schoolSlug, @NotNull UUID packageId, String name, String nic, LocalDate dob, String language,
			String instructorPreference, String town, String guardianName, String guardianPhone, boolean consent) {
	}

	record WalkInBody(@NotBlank String name, @NotBlank String phone, String nic, LocalDate dob, @NotNull UUID packageId, BigDecimal deposit,
			String method) {
	}

	record StageBody(@NotBlank String to) {
	}
}
