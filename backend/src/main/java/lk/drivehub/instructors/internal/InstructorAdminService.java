package lk.drivehub.instructors.internal;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import lk.drivehub.instructors.InstructorView;
import lk.drivehub.instructors.WeeklyGrid;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.error.ConflictException;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;
import lk.drivehub.shared.security.SchoolAccessChanged;
import lk.drivehub.tenancy.BranchView;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Instructors page "Add instructor" / "Edit" (owner only). An instructor with a mobile number signs
 * in to the instructor app with the usual SMS code. New instructors work Monday to Saturday, 6 am to
 * 7 pm until they change their hours in the app.
 */
@Service
@Transactional
class InstructorAdminService {

	private static final Set<String> LOCALES = Set.of("si", "ta", "en");

	private final InstructorRepository instructors;
	private final AvailabilityRepository availability;
	private final SchoolDirectory schools;
	private final ApplicationEventPublisher events;
	private final AuditTrail audit;
	private final Clock clock;
	private final BusinessZone zone;

	InstructorAdminService(InstructorRepository instructors, AvailabilityRepository availability, SchoolDirectory schools,
			ApplicationEventPublisher events, AuditTrail audit, Clock clock, BusinessZone zone) {
		this.instructors = instructors;
		this.availability = availability;
		this.schools = schools;
		this.events = events;
		this.audit = audit;
		this.clock = clock;
		this.zone = zone;
	}

	InstructorView create(CurrentUser user, UUID schoolId, Instructor.Details input) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		Instructor.Details d = checked(schoolId, input);
		if (instructors.existsByLicenceNo(d.licenceNo())) {
			throw duplicateLicence(d.licenceNo());
		}
		if (d.phoneE164() != null && instructors.existsBySchoolIdAndPhoneAndActiveTrue(schoolId, d.phoneE164())) {
			throw duplicatePhone(d.phoneE164());
		}
		Instructor i = instructors.saveAndFlush(new Instructor(schoolId, d));
		for (int day = 1; day <= 6; day++) {
			for (var slot : WeeklyGrid.SLOTS) {
				availability.save(new AvailabilityWindow(i.getId(), day, slot.start(), slot.end()));
			}
		}
		if (d.phoneE164() != null) {
			events.publishEvent(SchoolAccessChanged.grant(schoolId, Role.INSTRUCTOR, d.phoneE164(), d.name(), i.getId()));
		}
		audit.record("instructor.create", "instructor", i.getId(), schoolId, Map.of("name", d.name()));
		return i.toView();
	}

	/** A new licence expiry after renewal, classes, languages, branch, phone. A phone change moves the sign-in to the new number. */
	InstructorView update(CurrentUser user, UUID schoolId, UUID instructorId, Instructor.Details input) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		Instructor i = instructors.findById(instructorId).filter(x -> x.schoolId().equals(schoolId) && x.active())
			.orElseThrow(() -> new NotFoundException("instructor", instructorId));
		Instructor.Details d = checked(schoolId, input);
		if (instructors.existsByLicenceNoAndIdNot(d.licenceNo(), instructorId)) {
			throw duplicateLicence(d.licenceNo());
		}
		if (d.phoneE164() != null && instructors.existsBySchoolIdAndPhoneAndActiveTrueAndIdNot(schoolId, d.phoneE164(), instructorId)) {
			throw duplicatePhone(d.phoneE164());
		}
		String before = i.phone();
		i.update(d);
		if (before != null && !before.equals(d.phoneE164())) {
			events.publishEvent(SchoolAccessChanged.revoke(schoolId, Role.INSTRUCTOR, before));
		}
		if (d.phoneE164() != null) {
			events.publishEvent(SchoolAccessChanged.grant(schoolId, Role.INSTRUCTOR, d.phoneE164(), d.name(), instructorId));
		}
		audit.record("instructor.update", "instructor", instructorId, schoolId, Map.of("name", d.name()));
		return i.toView();
	}

	private Instructor.Details checked(UUID schoolId, Instructor.Details d) {
		String name = d.name() == null ? "" : d.name().strip().replaceAll("\\s+", " ");
		if (name.isEmpty() || name.length() > 120) {
			throw new InvalidParameterException("name", "Enter their name (up to 120 characters).");
		}
		if (!Set.of("female", "male").contains(String.valueOf(d.gender()))) {
			throw new InvalidParameterException("gender", "Choose female or male. Learners can ask for a female instructor.");
		}
		String phone = null;
		if (d.phoneE164() != null && !d.phoneE164().isBlank()) {
			phone = PhoneNumbers.normalizeMobile(d.phoneE164())
				.orElseThrow(() -> new InvalidParameterException("phone", "Enter their mobile number, for example 077 123 4567."));
		}
		if (d.branchId() == null || schools.branchesOf(List.of(schoolId)).stream().map(BranchView::id).noneMatch(d.branchId()::equals)) {
			throw new InvalidParameterException("branchId", "Choose one of your branches.");
		}
		String licence = d.licenceNo() == null ? "" : d.licenceNo().strip().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
		if (!licence.matches("[A-Z0-9/-]{3,30}")) {
			throw new InvalidParameterException("licenceNo", "Enter their DMT instructor licence number, for example DI-WP-1182.");
		}
		LocalDate today = zone.dateOf(clock.instant());
		if (d.licenceExpiry() == null || d.licenceExpiry().isBefore(today.minusYears(5)) || d.licenceExpiry().isAfter(today.plusYears(15))) {
			throw new InvalidParameterException("licenceExpiry", "Enter the licence expiry date.");
		}
		if (d.years() < 0 || d.years() > 60) {
			throw new InvalidParameterException("years", "Enter 0 to 60 years of experience.");
		}
		List<String> languages = d.languages() == null ? List.of() : d.languages().stream().distinct().toList();
		if (languages.isEmpty() || !LOCALES.containsAll(languages)) {
			throw new InvalidParameterException("languages", "Choose at least one language they teach in.");
		}
		List<VehicleClass> classes = d.classes() == null ? List.of() : d.classes().stream().distinct().toList();
		if (classes.isEmpty() || classes.contains(null)) {
			throw new InvalidParameterException("classes", "Choose at least one vehicle class they teach.");
		}
		return new Instructor.Details(d.branchId(), name, d.gender(), phone, licence, d.licenceExpiry(), d.years(), languages, classes);
	}

	private static ConflictException duplicateLicence(String licence) {
		return new ConflictException("duplicate-licence", "An instructor with licence " + licence + " is already registered.");
	}

	private static ConflictException duplicatePhone(String phone) {
		return new ConflictException("duplicate-instructor", PhoneNumbers.display(phone) + " is already one of your instructors.");
	}
}
