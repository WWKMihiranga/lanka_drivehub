package lk.drivehub.catalogue.internal;

import java.math.BigDecimal;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import lk.drivehub.catalogue.PackageView;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "School")
@RestController
class PackageController {

	private final PackageService packages;

	PackageController(PackageService packages) {
		this.packages = packages;
	}

	@Operation(summary = "Add a package; it is shown on the public profile at once (owner only)")
	@PostMapping("/schools/{schoolId}/packages")
	@ResponseStatus(HttpStatus.CREATED)
	PackageView create(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @RequestBody PackageBody body) {
		return packages.create(user, schoolId, body.details());
	}

	@Operation(summary = "Edit a package; students already enrolled keep their price (owner only)")
	@PutMapping("/schools/{schoolId}/packages/{packageId}")
	PackageView edit(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID packageId,
			@RequestBody PackageBody body) {
		return packages.update(user, schoolId, packageId, body.details());
	}

	@Operation(summary = "Show or hide a package on the public profile (owner only)")
	@PatchMapping("/schools/{schoolId}/packages/{packageId}")
	PackageView update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID packageId,
			@Valid @RequestBody Visibility body) {
		return packages.setVisible(user, schoolId, packageId, body.visible());
	}

	record Visibility(@NotNull Boolean visible) {
	}

	/** Field names match the frontend's Package type. Checked in {@link PackageService} so each field gets its own message. */
	record PackageBody(VehicleClass cls, String name, String transmission, Integer lessons, Integer theoryHours, Integer durationWeeks,
			BigDecimal price, Boolean instalments, Boolean trialVehicle, Boolean popular) {

		TrainingPackage.Details details() {
			return new TrainingPackage.Details(cls, name, transmission, lessons == null ? 0 : lessons, theoryHours == null ? 0 : theoryHours,
					durationWeeks == null ? 0 : durationWeeks, price, Boolean.TRUE.equals(instalments), !Boolean.FALSE.equals(trialVehicle),
					Boolean.TRUE.equals(popular));
		}
	}
}
