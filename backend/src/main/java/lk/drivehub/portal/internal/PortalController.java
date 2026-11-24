package lk.drivehub.portal.internal;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Portal")
@RestController
class PortalController {

	private final PortalService portal;

	PortalController(PortalService portal) {
		this.portal = portal;
	}

	@Operation(summary = "Student app data (DemoData shape)")
	@GetMapping("/me/portal")
	ResponseEntity<PortalData> student(@AuthenticationPrincipal CurrentUser user) {
		return noStore(portal.student(user));
	}

	@Operation(summary = "School portal data for one school (DemoData shape)")
	@GetMapping("/schools/{schoolId}/portal")
	ResponseEntity<PortalData> school(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId) {
		return noStore(portal.school(user, schoolId));
	}

	@Operation(summary = "Instructor app data (DemoData shape)")
	@GetMapping("/instructor/me/portal")
	ResponseEntity<PortalData> instructor(@AuthenticationPrincipal CurrentUser user) {
		return noStore(portal.instructor(user));
	}

	@Operation(summary = "Platform admin data (DemoData shape)")
	@GetMapping("/admin/portal")
	ResponseEntity<PortalData> admin(@AuthenticationPrincipal CurrentUser user) {
		return noStore(portal.admin(user));
	}

	private static <T> ResponseEntity<T> noStore(T body) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
	}

}
