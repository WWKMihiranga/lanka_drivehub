package lk.drivehub.fleet;

import java.time.LocalDate;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

/** Field names match the frontend's Vehicle type. */
public record VehicleView(UUID id, UUID schoolId, UUID branchId, String reg, String model, VehicleClass cls, String transmission,
		LocalDate revenueExpiry, LocalDate insuranceExpiry, LocalDate emissionExpiry, String status) {
}
