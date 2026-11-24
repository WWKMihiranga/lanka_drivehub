package lk.drivehub.devdata;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Shape of {@code devdata/demo-catalogue.json}. Field names follow the frontend's types.ts. */
record DemoCatalogue(List<SchoolRow> schools, List<BranchRow> branches, List<InstructorRow> instructors,
		List<VehicleRow> vehicles, List<PackageRow> packages, List<ReviewRow> reviews, List<NameRow> names, List<PlanRow> plan) {

	/** NAMES in seed.ts: the 40 demo learners. */
	record NameRow(String name, String gender, String language, String town) {
	}

	/** PLAN in seed.ts: school, package number, stage and weeks since enrolling, index-aligned with names. */
	record PlanRow(String school, int pkg, String stage, int weeksIn) {
	}

	record SchoolRow(String id, String slug, String name, String tagline, String about, String town, String district, String dmtReg,
			boolean verified, String status, BigDecimal rating, int reviewCount, int passRate, int yearsActive, List<String> languages,
			List<String> classes, boolean femaleInstructors, String phone, String monogram, int hue, List<String> photos,
			String plan) {
	}

	record BranchRow(String id, String schoolId, String name, String address, String town, BigDecimal lat, BigDecimal lon,
			String hours) {
	}

	record InstructorRow(String id, String schoolId, String branchId, String name, String gender, List<String> languages,
			List<String> classes, String licenceNo, LocalDate licenceExpiry, BigDecimal rating, int years) {
	}

	record VehicleRow(String id, String schoolId, String branchId, String reg, String model, String cls, String transmission,
			LocalDate revenueExpiry, LocalDate insuranceExpiry, LocalDate emissionExpiry, String status) {
	}

	record PackageRow(String id, String schoolId, String cls, String name, String transmission, int lessons, int theoryHours,
			int durationWeeks, BigDecimal price, boolean instalments, boolean trialVehicle, Boolean popular, int sort) {
	}

	record ReviewRow(String id, String schoolId, String author, String town, int rating, String text, String cls, int daysAgo) {
	}
}
