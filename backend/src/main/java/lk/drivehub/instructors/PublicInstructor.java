package lk.drivehub.instructors;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

/** What the marketplace may show about an instructor. No licence number or expiry. */
public record PublicInstructor(UUID id, UUID schoolId, UUID branchId, String name, String gender, List<String> languages,
		List<VehicleClass> classes, BigDecimal rating, int years) {
}
