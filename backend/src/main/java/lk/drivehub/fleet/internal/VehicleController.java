package lk.drivehub.fleet.internal;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;

import lk.drivehub.fleet.VehicleView;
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
class VehicleController {

	private final FleetService fleet;

	VehicleController(FleetService fleet) {
		this.fleet = fleet;
	}

	@Operation(summary = "Add a vehicle with its document expiry dates (school office)")
	@PostMapping("/schools/{schoolId}/vehicles")
	@ResponseStatus(HttpStatus.CREATED)
	VehicleView create(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @RequestBody VehicleBody body) {
		return fleet.create(user, schoolId, body.details());
	}

	@Operation(summary = "Edit a vehicle's details and document expiry dates (school office)")
	@PutMapping("/schools/{schoolId}/vehicles/{vehicleId}")
	VehicleView edit(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID vehicleId,
			@RequestBody VehicleBody body) {
		return fleet.update(user, schoolId, vehicleId, body.details());
	}

	@Operation(summary = "Set a vehicle's status (active / maintenance)")
	@PatchMapping("/schools/{schoolId}/vehicles/{vehicleId}")
	VehicleView update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID vehicleId,
			@jakarta.validation.Valid @RequestBody StatusChange body) {
		return fleet.setStatus(user, schoolId, vehicleId, body.status());
	}

	record StatusChange(@NotBlank String status) {
	}

	/** Field names match the frontend's Vehicle type. Checked in {@link FleetService} so each field gets its own message. */
	record VehicleBody(UUID branchId, String reg, String model, VehicleClass cls, String transmission, LocalDate revenueExpiry,
			LocalDate insuranceExpiry, LocalDate emissionExpiry) {

		Vehicle.Details details() {
			return new Vehicle.Details(branchId, reg, model, cls, transmission, revenueExpiry, insuranceExpiry, emissionExpiry);
		}
	}
}
