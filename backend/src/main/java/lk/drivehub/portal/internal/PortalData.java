package lk.drivehub.portal.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.billing.PaymentRow;
import lk.drivehub.catalogue.PackageView;
import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.fleet.VehicleView;
import lk.drivehub.platform.LeadView;
import lk.drivehub.scheduling.EventView;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.tenancy.BranchView;

/**
 * The frontend's DemoData, plus a few area-specific extras (null where they don't apply, and
 * then left out of the JSON).
 */
record PortalData(List<School> schools, List<BranchView> branches, List<Instructor> instructors, List<VehicleView> vehicles,
		List<PackageView> packages, List<Student> students, List<EnrolmentView> enrolments, List<EventView> events,
		List<PaymentRow> payments, List<Object> reviews, List<LeadView> leads, List<Object> notices,
		/** School portal: booking rules, staff roster, upcoming leave. */
		Settings settings, List<lk.drivehub.tenancy.StaffView> staff, List<lk.drivehub.instructors.LeaveView> leave,
		/** Every portal: licence rule library defaults in effect today (frontend LICENCE_RULES). */
		Map<String, Number> licenceRules,
		/** Admin: subscription plans and platform figures. */
		List<Plan> plans, Platform platform,
		/** Student: sharing per school, reminder choice, pending deletion. */
		Privacy privacy) {

	PortalData(List<School> schools, List<BranchView> branches, List<Instructor> instructors, List<VehicleView> vehicles,
			List<PackageView> packages, List<Student> students, List<EnrolmentView> enrolments, List<EventView> events,
			List<PaymentRow> payments, List<Object> reviews, List<LeadView> leads, List<Object> notices) {
		this(schools, branches, instructors, vehicles, packages, students, enrolments, events, payments, reviews, leads, notices, null, null,
				null, null, null, null, null);
	}

	PortalData withSchoolExtras(Settings s, List<lk.drivehub.tenancy.StaffView> st, List<lk.drivehub.instructors.LeaveView> l) {
		return new PortalData(schools, branches, instructors, vehicles, packages, students, enrolments, events, payments, reviews, leads,
				notices, s, st, l, licenceRules, plans, platform, privacy);
	}

	PortalData withLicenceRules(Map<String, Number> rules) {
		return new PortalData(schools, branches, instructors, vehicles, packages, students, enrolments, events, payments, reviews, leads,
				notices, settings, staff, leave, rules, plans, platform, privacy);
	}

	PortalData withAdmin(List<Plan> p, Platform f) {
		return new PortalData(schools, branches, instructors, vehicles, packages, students, enrolments, events, payments, reviews, leads,
				notices, settings, staff, leave, licenceRules, p, f, privacy);
	}

	PortalData withPrivacy(Privacy p) {
		return new PortalData(schools, branches, instructors, vehicles, packages, students, enrolments, events, payments, reviews, leads,
				notices, settings, staff, leave, licenceRules, plans, platform, p);
	}

	record Settings(int cancelCutoffHours, int depositPercent, BigDecimal bookingBalanceLimit, int lessonMinutes, int maxInstalments) {
	}

	/** As on the admin Plans page: 0 = unlimited. */
	record Plan(String code, String name, BigDecimal price, int students, int sms, int branches) {
	}

	/**
	 * Admin overview. {@code liveDelta}: % change in live schools since the 1st of the month (null
	 * without a baseline). {@code growth}: live schools at each of the last six month ends.
	 */
	record Platform(Integer liveDelta, long smsSentThisMonth, long smsAllowance, List<Bar> growth) {
	}

	record Bar(String label, int value) {
	}

	record Privacy(Map<UUID, Boolean> sharing, boolean smsReminders, Instant deletionDue) {
	}

	record School(UUID id, String slug, String name, String tagline, String about, String town, String district, String dmtReg,
			boolean verified, String status, BigDecimal rating, int reviewCount, int passRate, int yearsActive, List<String> languages,
			List<VehicleClass> classes, boolean femaleInstructors, String phone, String monogram, int hue, List<String> photos, String plan,
			Instant appliedAt) {
	}

	/** Licence fields are null outside the instructor's own school. */
	record Instructor(UUID id, UUID schoolId, UUID branchId, String name, String gender, List<String> languages, List<VehicleClass> classes,
			String licenceNo, LocalDate licenceExpiry, BigDecimal rating, int years, String phone) {
	}

	record Student(UUID id, String name, String nic, LocalDate dob, String phone, String email, String language, String gender, String town,
			Guardian guardian) {
	}

	record Guardian(String name, String phone, String relation) {
	}
}
