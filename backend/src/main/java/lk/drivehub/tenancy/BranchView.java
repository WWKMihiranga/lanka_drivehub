package lk.drivehub.tenancy;

import java.math.BigDecimal;
import java.util.UUID;

public record BranchView(UUID id, UUID schoolId, String name, String address, String town, BigDecimal lat, BigDecimal lon,
		String hours) {
}
