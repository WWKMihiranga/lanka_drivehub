package lk.drivehub.tenancy.internal;

import java.math.BigDecimal;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.tenancy.BranchView;
import lk.drivehub.tenancy.SchoolSettingsView;
import lk.drivehub.tenancy.StaffView;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The owner's Settings page: booking rules, public profile, branches and staff. Owners only (not front desk). */
@Tag(name = "School")
@RestController
class SchoolOwnerController {

	private final SchoolOwnerService owner;

	SchoolOwnerController(SchoolOwnerService owner) {
		this.owner = owner;
	}

	@Operation(summary = "Booking rules: free-cancellation cut-off, deposit percent, balance limit (owner only)")
	@PutMapping("/schools/{schoolId}/settings")
	SchoolSettingsView rules(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @RequestBody Rules body) {
		return owner.updateRules(user, schoolId, body.cancelCutoffHours(), body.depositPercent(), body.bookingBalanceLimit());
	}

	@Operation(summary = "Public profile: tagline, about, phone, languages, photos, years in business; omitted fields stay (owner only)")
	@PatchMapping("/schools/{schoolId}/profile")
	ResponseEntity<Void> profile(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId,
			@RequestBody SchoolOwnerService.Profile body) {
		owner.updateProfile(user, schoolId, body);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "Add a branch (owner only)")
	@PostMapping("/schools/{schoolId}/branches")
	@ResponseStatus(HttpStatus.CREATED)
	BranchView addBranch(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @RequestBody BranchBody body) {
		return owner.createBranch(user, schoolId, body.details());
	}

	@Operation(summary = "Edit a branch (owner only)")
	@PutMapping("/schools/{schoolId}/branches/{branchId}")
	BranchView editBranch(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID branchId,
			@RequestBody BranchBody body) {
		return owner.updateBranch(user, schoolId, branchId, body.details());
	}

	@Operation(summary = "Add an owner, front desk or accountant; they sign in with their mobile number (owner only)")
	@PostMapping("/schools/{schoolId}/staff")
	@ResponseStatus(HttpStatus.CREATED)
	StaffView addStaff(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @RequestBody StaffBody body) {
		return owner.addStaff(user, schoolId, body.name(), body.phone(), body.role());
	}

	@Operation(summary = "Change a staff member's name or role (owner only)")
	@PutMapping("/schools/{schoolId}/staff/{staffId}")
	StaffView editStaff(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID staffId,
			@RequestBody StaffBody body) {
		return owner.updateStaff(user, schoolId, staffId, body.name(), body.role());
	}

	@Operation(summary = "Remove a staff member and end their sign-in for this school (owner only)")
	@DeleteMapping("/schools/{schoolId}/staff/{staffId}")
	ResponseEntity<Void> removeStaff(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID staffId) {
		owner.removeStaff(user, schoolId, staffId);
		return ResponseEntity.noContent().build();
	}

	record Rules(Integer cancelCutoffHours, Integer depositPercent, BigDecimal bookingBalanceLimit) {
	}

	/** {@code location} is "lat, lon" as copied from Google Maps; {@code lat}/{@code lon} may be sent instead. */
	record BranchBody(String name, String address, String town, String hours, String location, BigDecimal lat, BigDecimal lon) {

		Branch.Details details() {
			BigDecimal la = lat, lo = lon;
			if (location != null && location.contains(",")) {
				String[] parts = location.split(",", 2);
				try {
					la = new BigDecimal(parts[0].strip());
					lo = new BigDecimal(parts[1].strip());
				}
				catch (NumberFormatException e) {
					la = null;
					lo = null;
				}
			}
			return new Branch.Details(name, address, town, hours, la, lo);
		}
	}

	record StaffBody(String name, String phone, String role) {
	}
}
