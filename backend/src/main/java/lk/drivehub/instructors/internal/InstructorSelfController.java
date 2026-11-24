package lk.drivehub.instructors.internal;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lk.drivehub.instructors.WeeklyGrid;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Instructor")
@RestController
class InstructorSelfController {

	private final InstructorSelfService self;

	InstructorSelfController(InstructorSelfService self) {
		this.self = self;
	}

	@Operation(summary = "My weekly hours: open[day][part], Monday-Saturday × early/morning/afternoon/evening")
	@GetMapping("/instructor/me/availability")
	WeeklyGrid availability(@AuthenticationPrincipal CurrentUser user) {
		return self.grid(user);
	}

	@Operation(summary = "Save my weekly hours")
	@PutMapping("/instructor/me/availability")
	WeeklyGrid saveAvailability(@AuthenticationPrincipal CurrentUser user, @RequestBody WeeklyGrid grid) {
		return self.saveGrid(user, grid);
	}

	@Operation(summary = "Ask the school for a day off")
	@PostMapping("/instructor/me/leave")
	@ResponseStatus(HttpStatus.CREATED)
	Created requestLeave(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody LeaveRequest req) {
		return new Created(self.requestLeave(user, req.date(), req.reason()));
	}

	record LeaveRequest(@NotNull LocalDate date, @Size(max = 200) String reason) {
	}

	record Created(UUID id) {
	}
}
