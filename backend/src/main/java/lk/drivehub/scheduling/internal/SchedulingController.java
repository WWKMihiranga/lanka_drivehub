package lk.drivehub.scheduling.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lk.drivehub.scheduling.EventView;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Booking rejections are 422 {@code slot-unavailable} with {@code problems}: the frontend's
 * SlotProblem codes ({@code instructor_busy}, {@code balance}...).
 */
@RestController
class SchedulingController {

	private final BookingService booking;

	SchedulingController(BookingService booking) {
		this.booking = booking;
	}

	/* ------------------------------- school ------------------------------- */

	@Tag(name = "School")
	@Operation(summary = "Book a lesson (checks instructor, vehicle and student together)")
	@PostMapping("/schools/{schoolId}/lessons")
	@ResponseStatus(HttpStatus.CREATED)
	EventView book(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @Valid @RequestBody SchoolBooking b) {
		return booking.bookForSchool(user, schoolId, b.enrolmentId(), b.start(), b.instructorId(), b.vehicleId());
	}

	@Tag(name = "School")
	@Operation(summary = "Book a theory class, DMT written test, DMT trial or NTMI medical")
	@PostMapping("/schools/{schoolId}/appointments")
	@ResponseStatus(HttpStatus.CREATED)
	EventView appointment(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @RequestBody BookingService.Appointment b) {
		return booking.createAppointment(user, schoolId, b);
	}

	/* ------------------------------- student ------------------------------- */

	@Tag(name = "Student")
	@Operation(summary = "Bookable start times for a day")
	@GetMapping("/me/enrolments/{enrolmentId}/slots")
	List<BookingService.Slot> slots(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID enrolmentId,
			@RequestParam LocalDate date) {
		return booking.studentSlots(user, enrolmentId, date);
	}

	@Tag(name = "Student")
	@Operation(summary = "Book a lesson with my regular instructor")
	@PostMapping("/me/lessons")
	@ResponseStatus(HttpStatus.CREATED)
	EventView bookMine(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody StudentBooking b) {
		return booking.bookForStudent(user, b.enrolmentId(), b.start());
	}

	/* ------------------------------- shared ------------------------------- */

	@Tag(name = "Calendar")
	@Operation(summary = "Move a lesson or appointment (students: their own lessons, outside the cut-off)")
	@PostMapping("/events/{eventId}/reschedule")
	EventView reschedule(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID eventId, @RequestBody Move b) {
		return booking.reschedule(user, eventId, b.start());
	}

	@Tag(name = "Calendar")
	@Operation(summary = "Record a written test or trial result (school office)")
	@PostMapping("/events/{eventId}/result")
	EventView result(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID eventId, @RequestBody Result b) {
		return booking.result(user, eventId, Boolean.TRUE.equals(b.passed()));
	}

	record Move(Instant start) {
	}

	record Result(Boolean passed) {
	}

	@Tag(name = "Calendar")
	@Operation(summary = "Cancel an upcoming lesson (students: free up to the school's cut-off)")
	@PostMapping("/events/{eventId}/cancel")
	EventView cancel(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID eventId) {
		return booking.cancel(user, eventId);
	}

	@Tag(name = "Calendar")
	@Operation(summary = "Mark a lesson completed or no-show (office staff, or the lesson's instructor)")
	@PostMapping("/events/{eventId}/attendance")
	EventView attendance(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID eventId, @Valid @RequestBody Attendance b) {
		return booking.attendance(user, eventId, b.status());
	}

	/* ------------------------------- instructor ------------------------------- */

	@Tag(name = "Instructor")
	@Operation(summary = "Finish a lesson: skill ratings and a note for the student (safe to repeat)")
	@PostMapping("/instructor/me/lessons/{eventId}/complete")
	EventView complete(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID eventId, @Valid @RequestBody LessonResult b) {
		return booking.complete(user, eventId, b.skills(), b.note());
	}

	record SchoolBooking(@NotNull UUID enrolmentId, @NotNull Instant start, UUID instructorId, @NotNull UUID vehicleId) {
	}

	record StudentBooking(@NotNull UUID enrolmentId, @NotNull Instant start) {
	}

	record Attendance(@NotBlank String status) {
	}

	record LessonResult(@NotNull Map<String, Integer> skills, @Size(max = 1000) String note) {
	}
}
