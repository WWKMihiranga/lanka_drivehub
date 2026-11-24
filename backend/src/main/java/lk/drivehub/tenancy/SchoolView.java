package lk.drivehub.tenancy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

/** A school as other modules see it. Status values: active, pending, suspended, rejected. */
public record SchoolView(
		UUID id,
		String slug,
		String name,
		String tagline,
		String about,
		String town,
		String district,
		String dmtReg,
		boolean verified,
		String status,
		BigDecimal rating,
		int reviewCount,
		int passRate,
		int yearsActive,
		List<String> languages,
		List<VehicleClass> classes,
		boolean femaleInstructors,
		String phone,
		String monogram,
		int hue,
		List<String> photos,
		UUID planId,
		Instant appliedAt,
		/** First approval; null while pending or if never approved. */
		Instant approvedAt) {
}
