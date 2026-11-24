package lk.drivehub.instructors;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

/** Full instructor record for the instructor's own school (includes the DMT licence). */
public record InstructorView(UUID id, UUID schoolId, UUID branchId, String name, String gender, List<String> languages,
		List<VehicleClass> classes, String licenceNo, LocalDate licenceExpiry, BigDecimal rating, int years, String phone, boolean active) {
}
