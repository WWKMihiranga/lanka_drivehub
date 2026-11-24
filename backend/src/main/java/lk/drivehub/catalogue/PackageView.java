package lk.drivehub.catalogue;

import java.math.BigDecimal;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

public record PackageView(UUID id, UUID schoolId, VehicleClass cls, String name, String transmission, int lessons, int theoryHours,
		int durationWeeks, BigDecimal price, boolean instalments, boolean trialVehicle, boolean popular, boolean visible) {
}
