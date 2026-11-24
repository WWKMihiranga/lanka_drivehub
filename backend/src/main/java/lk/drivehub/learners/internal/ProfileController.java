package lk.drivehub.learners.internal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.learners.Learners;
import lk.drivehub.learners.StudentChanges;
import lk.drivehub.learners.StudentRecord;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Profile page: the student's own name, app and SMS language, and home town. */
@Tag(name = "Student")
@RestController
class ProfileController {

	private final Learners learners;

	ProfileController(Learners learners) {
		this.learners = learners;
	}

	@Operation(summary = "Change my name, language (app and SMS) or home town")
	@PatchMapping("/me/profile")
	StudentRecord update(@AuthenticationPrincipal CurrentUser user, @RequestBody Own body) {
		return learners.update(user.requireStudent(), StudentChanges.own(body.name(), body.language(), body.town()));
	}

	record Own(String name, String language, String town) {
	}
}
