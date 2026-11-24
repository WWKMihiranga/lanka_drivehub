package lk.drivehub.tenancy.internal;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.error.ConflictException;
import lk.drivehub.shared.security.SchoolAccessChanged;
import lk.drivehub.tenancy.BranchView;
import lk.drivehub.tenancy.StaffView;

import org.springframework.context.ApplicationEventPublisher;

import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;
import lk.drivehub.tenancy.SchoolSettingsView;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The owner's Settings page: booking rules and the public tagline. Owners only (not front desk). */
@Service
@Transactional
class SchoolOwnerService {

	private final SchoolRepository schools;
	private final SchoolSettingsRepository settings;
	private final Clock clock;
	private final lk.drivehub.shared.audit.AuditTrail audit;
	private final StaffMemberRepository staff;
	private final BranchRepository branches;
	private final ApplicationEventPublisher events;

	SchoolOwnerService(SchoolRepository schools, SchoolSettingsRepository settings, Clock clock, lk.drivehub.shared.audit.AuditTrail audit,
			StaffMemberRepository staff, BranchRepository branches, ApplicationEventPublisher events) {
		this.audit = audit;
		this.staff = staff;
		this.branches = branches;
		this.events = events;
		this.schools = schools;
		this.settings = settings;
		this.clock = clock;
	}

	/**
	 * Ranges match the Settings page sliders: cancel cut-off 2-48 hours (even), deposit 10-100 % (steps
	 * of 5). The balance limit (unpaid amount above which lessons can't be booked) is 0-500,000.
	 */
	SchoolSettingsView updateRules(CurrentUser user, UUID schoolId, Integer cutoffHours, Integer depositPercent, BigDecimal balanceLimit) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		SchoolSettings s = settings.findById(schoolId).orElseThrow(() -> new NotFoundException("school settings", schoolId));
		var current = s.toView();
		int cutoff = cutoffHours == null ? current.cancelCutoffHours() : cutoffHours;
		int deposit = depositPercent == null ? current.depositPercent() : depositPercent;
		BigDecimal limit = balanceLimit == null ? current.bookingBalanceLimit() : balanceLimit;
		if (cutoff < 2 || cutoff > 48 || cutoff % 2 != 0) {
			throw new InvalidParameterException("cancelCutoffHours", "Choose 2 to 48 hours, in steps of 2.");
		}
		if (deposit < 10 || deposit > 100 || deposit % 5 != 0) {
			throw new InvalidParameterException("depositPercent", "Choose 10 % to 100 %, in steps of 5.");
		}
		if (limit.signum() < 0 || limit.compareTo(BigDecimal.valueOf(500_000)) > 0) {
			throw new InvalidParameterException("bookingBalanceLimit", "Choose Rs 0 to Rs 500,000.");
		}
		s.update(cutoff, deposit, limit, clock.instant());
		var after = s.toView();
		if (!after.equals(current)) {
			audit.record("school.settings", "school", schoolId, schoolId, java.util.Map.of("cancelCutoffHours", cutoff, "depositPercent", deposit,
					"bookingBalanceLimit", limit));
		}
		return after;
	}

	/* ---- Public profile ------------------------------------------------ */

	/** Library photo keys (src/lib/media.ts) or, later, stored file ids. */
	private static final Pattern PHOTO_KEY = Pattern.compile("[A-Za-z0-9_-]{1,60}");

	private static final Set<String> LOCALES = Set.of("si", "ta", "en");

	/**
	 * Settings page "Public profile": tagline, about text, phone, teaching languages, photos and years
	 * in business. Null fields are left as they are. The name and DMT registration are the registered
	 * details and only change through the platform team.
	 */
	void updateProfile(CurrentUser user, UUID schoolId, Profile p) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		School school = schools.findById(schoolId).orElseThrow(() -> new NotFoundException("school", schoolId));
		if (p.tagline() != null) {
			String t = p.tagline().strip();
			if (t.length() > 200) {
				throw new InvalidParameterException("tagline", "Keep the tagline under 200 characters.");
			}
			school.setTagline(t);
		}
		String about = p.about() == null ? null : p.about().strip();
		if (about != null && about.length() > 2000) {
			throw new InvalidParameterException("about", "Keep the description under 2,000 characters.");
		}
		String phone = null;
		if (p.phone() != null) {
			phone = PhoneNumbers.normalizeMobile(p.phone()).or(() -> landline(p.phone()))
				.orElseThrow(() -> new InvalidParameterException("phone", "Enter the school's phone number, for example 011 281 4412."));
		}
		List<String> languages = p.languages() == null ? null : p.languages().stream().distinct().toList();
		if (languages != null && (languages.isEmpty() || !LOCALES.containsAll(languages))) {
			throw new InvalidParameterException("languages", "Choose at least one teaching language.");
		}
		List<String> photos = p.photos() == null ? null : p.photos().stream().distinct().toList();
		if (photos != null && (photos.size() > 8 || !photos.stream().allMatch(k -> PHOTO_KEY.matcher(k).matches()))) {
			throw new InvalidParameterException("photos", "Choose up to 8 photos.");
		}
		if (p.yearsActive() != null && (p.yearsActive() < 0 || p.yearsActive() > 100)) {
			throw new InvalidParameterException("yearsActive", "Enter 0 to 100 years.");
		}
		school.updateProfile(about, phone, languages, photos, p.yearsActive());
		audit.record("school.profile", "school", schoolId, schoolId, Map.of("fields", p.changedFields()));
	}

	/** Landlines are kept as typed digits (e.g. 0112814412); mobiles are stored in E.164. */
	private static java.util.Optional<String> landline(String input) {
		String digits = input.replaceAll("[\\s()-]", "");
		return digits.matches("0\\d{9}") ? java.util.Optional.of(digits) : java.util.Optional.empty();
	}

	record Profile(String tagline, String about, String phone, List<String> languages, List<String> photos, Integer yearsActive) {

		List<String> changedFields() {
			var f = new java.util.ArrayList<String>();
			if (tagline != null) f.add("tagline");
			if (about != null) f.add("about");
			if (phone != null) f.add("phone");
			if (languages != null) f.add("languages");
			if (photos != null) f.add("photos");
			if (yearsActive != null) f.add("yearsActive");
			return f;
		}
	}

	/* ---- Branches ------------------------------------------------------- */

	/** Owner only. A branch's map location is "lat, lon" inside Sri Lanka. */
	BranchView createBranch(CurrentUser user, UUID schoolId, Branch.Details input) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		Branch b = branches.saveAndFlush(new Branch(schoolId, checked(input)));
		audit.record("branch.create", "branch", b.getId(), schoolId, Map.of("name", b.toView().name()));
		return b.toView();
	}

	BranchView updateBranch(CurrentUser user, UUID schoolId, UUID branchId, Branch.Details input) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		Branch b = branches.findById(branchId).filter(x -> x.schoolId().equals(schoolId)).orElseThrow(() -> new NotFoundException("branch", branchId));
		b.update(checked(input));
		audit.record("branch.update", "branch", branchId, schoolId, Map.of("name", b.toView().name()));
		return b.toView();
	}

	private static Branch.Details checked(Branch.Details d) {
		String name = text(d.name(), 120, "name", "Enter the branch name (up to 120 characters).");
		String address = text(d.address(), 200, "address", "Enter the address (up to 200 characters).");
		String town = text(d.town(), 80, "town", "Enter the town.");
		String hours = d.hours() == null ? "" : d.hours().strip();
		if (hours.length() > 120) {
			throw new InvalidParameterException("hours", "Keep the opening hours under 120 characters.");
		}
		// Sri Lanka, with a margin: 5.7-10.0 N, 79.4-82.0 E.
		if (d.lat() == null || d.lon() == null || d.lat().doubleValue() < 5.7 || d.lat().doubleValue() > 10.0 || d.lon().doubleValue() < 79.4
				|| d.lon().doubleValue() > 82.0) {
			throw new InvalidParameterException("location", "Paste the map location from Google Maps, for example 6.8720, 79.8890.");
		}
		return new Branch.Details(name, address, town, hours, d.lat().setScale(6, java.math.RoundingMode.HALF_UP),
				d.lon().setScale(6, java.math.RoundingMode.HALF_UP));
	}

	/* ---- Staff ---------------------------------------------------------- */

	/** Office roles the owner manages on the Settings page. Instructors are managed on the Instructors page. */
	static final Map<String, Role> STAFF_ROLES = Map.of("owner", Role.SCHOOL_OWNER, "front_desk", Role.FRONT_DESK, "accountant", Role.ACCOUNTANT);

	/**
	 * Adds a staff member. With their mobile number they can sign in at once with the usual SMS code;
	 * the account is created for that number if it is new.
	 */
	StaffView addStaff(CurrentUser user, UUID schoolId, String name, String phone, String role) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		String n = text(name, 120, "name", "Enter their name.");
		String mobile = PhoneNumbers.normalizeMobile(phone == null ? "" : phone)
			.orElseThrow(() -> new InvalidParameterException("phone", "Enter their mobile number, for example 077 123 4567."));
		Role r = staffRole(role);
		if (staff.existsBySchoolIdAndPhoneAndActiveTrue(schoolId, mobile)) {
			throw new ConflictException("duplicate-staff", PhoneNumbers.display(mobile) + " is already on your staff list.");
		}
		StaffMember m = staff.saveAndFlush(new StaffMember(schoolId, n, mobile, role));
		events.publishEvent(SchoolAccessChanged.grant(schoolId, r, mobile, n, null));
		audit.record("staff.add", "staff", m.getId(), schoolId, Map.of("role", role));
		return m.toView();
	}

	/** Name and role. A role change takes effect at their next sign-in or token refresh (within 15 minutes). */
	StaffView updateStaff(CurrentUser user, UUID schoolId, UUID staffId, String name, String role) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		StaffMember m = ownedStaff(schoolId, staffId);
		String n = text(name, 120, "name", "Enter their name.");
		Role to = staffRole(role);
		Role from = STAFF_ROLES.get(m.role());
		if (from == Role.SCHOOL_OWNER && to != Role.SCHOOL_OWNER) {
			requireAnotherOwner(schoolId, m);
		}
		m.update(n, role);
		if (m.phone() != null && from != to) {
			events.publishEvent(SchoolAccessChanged.revoke(schoolId, from, m.phone()));
			events.publishEvent(SchoolAccessChanged.grant(schoolId, to, m.phone(), n, null));
		}
		audit.record("staff.update", "staff", staffId, schoolId, Map.of("role", role));
		return m.toView();
	}

	/** Removes them from the roster and ends their sign-in for this school. The school always keeps one owner. */
	void removeStaff(CurrentUser user, UUID schoolId, UUID staffId) {
		user.requireSchool(schoolId, Set.of(Role.SCHOOL_OWNER));
		StaffMember m = ownedStaff(schoolId, staffId);
		Role r = STAFF_ROLES.get(m.role());
		if (r == Role.SCHOOL_OWNER) {
			requireAnotherOwner(schoolId, m);
		}
		m.deactivate();
		if (m.phone() != null && r != null) {
			events.publishEvent(SchoolAccessChanged.revoke(schoolId, r, m.phone()));
		}
		audit.record("staff.remove", "staff", staffId, schoolId, Map.of("role", m.role()));
	}

	private StaffMember ownedStaff(UUID schoolId, UUID staffId) {
		// Instructors' roster rows are managed on the Instructors page.
		return staff.findById(staffId).filter(x -> x.schoolId().equals(schoolId) && x.active() && STAFF_ROLES.containsKey(x.role()))
			.orElseThrow(() -> new NotFoundException("staff member", staffId));
	}

	private void requireAnotherOwner(UUID schoolId, StaffMember leaving) {
		boolean another = staff.findBySchoolIdAndActiveTrueOrderByCreatedAtAscIdAsc(schoolId).stream()
			.anyMatch(x -> "owner".equals(x.role()) && !x.getId().equals(leaving.getId()));
		if (!another) {
			throw new ConflictException("last-owner", "A school needs at least one owner. Add another owner first.");
		}
	}

	private static Role staffRole(String role) {
		Role r = role == null ? null : STAFF_ROLES.get(role);
		if (r == null) {
			throw new InvalidParameterException("role", "Choose owner, front desk or accountant.");
		}
		return r;
	}

	private static String text(String value, int max, String field, String message) {
		String v = value == null ? "" : value.strip().replaceAll("\\s+", " ");
		if (v.isEmpty() || v.length() > max) {
			throw new InvalidParameterException(field, message);
		}
		return v;
	}
}
