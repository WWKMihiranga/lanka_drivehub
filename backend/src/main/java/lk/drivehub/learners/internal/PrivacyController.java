package lk.drivehub.learners.internal;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Profile page "What each school can see" and "Delete my account". ("Download my data" is GET /me/data-export.) */
@Tag(name = "Me")
@RestController
class PrivacyController {

	private final PrivacyService privacy;

	PrivacyController(PrivacyService privacy) {
		this.privacy = privacy;
	}

	@Operation(summary = "Share (or stop sharing) my details with a school I enrolled with")
	@PutMapping("/me/consents/{schoolId}")
	Map<String, Object> consent(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @Valid @RequestBody Consent body) {
		privacy.setSharing(user.requireStudent(), schoolId, body.share());
		return Map.of("schoolId", schoolId, "share", body.share());
	}

	@Operation(summary = "Ask for my account to be deleted (runs after a grace period; confirmed by SMS)")
	@PostMapping("/me/data-requests")
	@ResponseStatus(HttpStatus.ACCEPTED)
	Map<String, Object> request(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody Request body) {
		if (!"delete".equals(body.type())) {
			throw new InvalidParameterException("type", "Use GET /me/data-export to download your data.");
		}
		Instant due = privacy.requestDeletion(user.requireStudent());
		return Map.of("type", "delete", "status", "received", "dueAt", due);
	}

	record Consent(@NotNull Boolean share) {
	}

	record Request(@NotNull @Pattern(regexp = "export|delete") String type) {
	}
}
