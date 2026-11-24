package lk.drivehub.catalogue.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

/**
 * JSON shapes for the public marketplace. Field names match the frontend's src/lib/types.ts
 * (School, Branch, Package, Review, Instructor); extra fields are marked.
 */
final class PublicDtos {

	private PublicDtos() {
	}

	record PublicSchool(
			UUID id, String slug, String name, String tagline, String about, String town, String district, String dmtReg,
			boolean verified, String status, double rating, int reviewCount, int passRate, int yearsActive,
			List<String> languages, List<VehicleClass> classes, boolean femaleInstructors, String phone, String monogram, int hue,
			List<String> photos, String plan, Instant appliedAt,
			/** Extra: cheapest visible package, overall ("all") and per class. */
			Map<String, BigDecimal> fromPrice,
			/** Extra: first branch location, for map pins. */
			Pin pin,
			/** Extra: towns a search should match (home town, branch towns, nearby towns). */
			List<String> serviceTowns) {
	}

	record Pin(double lat, double lon) {
	}

	record PublicBranch(UUID id, UUID schoolId, String name, String address, String town, double lat, double lon, String hours) {
	}

	record PublicInstructorDto(UUID id, UUID schoolId, UUID branchId, String name, String gender, List<String> languages,
			List<VehicleClass> classes, double rating, int years) {
	}

	record PublicPackage(UUID id, UUID schoolId, VehicleClass cls, String name, String transmission, int lessons, int theoryHours,
			int durationWeeks, BigDecimal price, boolean instalments, boolean trialVehicle, boolean popular) {
	}

	record PublicReview(UUID id, UUID schoolId, String author, String town, int rating, String text, Instant date, VehicleClass cls,
			/** Extra, featured reviews only. */
			String schoolName) {
	}

	record SchoolProfile(PublicSchool school, List<PublicBranch> branches, List<PublicInstructorDto> instructors,
			List<PublicPackage> packages) {
	}

	/** Home page figures. */
	record PublicStats(int activeSchools, int avgPassRate, BigDecimal carFrom, Map<VehicleClass, ClassStats> classes) {
	}

	/** Per licence class, across all listed schools (home page category cards). */
	record ClassStats(int packages, BigDecimal manualFrom, BigDecimal autoFrom, int avgWeeks, int avgLessons) {
	}
}
