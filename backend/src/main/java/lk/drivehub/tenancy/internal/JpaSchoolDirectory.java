package lk.drivehub.tenancy.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.tenancy.BranchView;
import lk.drivehub.tenancy.SchoolDirectory;
import lk.drivehub.tenancy.SchoolView;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class JpaSchoolDirectory implements SchoolDirectory {

	static final String ACTIVE = "active";

	private static final java.util.Set<String> STATUSES = java.util.Set.of("active", "pending", "suspended", "rejected");

	private final SchoolRepository schools;
	private final BranchRepository branches;
	private static final List<String> ROLE_ORDER = List.of("owner", "front_desk", "accountant", "instructor");

	private final SchoolSettingsRepository settings;
	private final StaffMemberRepository staff;
	private final java.time.Clock clock;

	private final SchoolApplications applications;

	JpaSchoolDirectory(SchoolRepository schools, BranchRepository branches, SchoolSettingsRepository settings, StaffMemberRepository staff,
			java.time.Clock clock, SchoolApplications applications) {
		this.applications = applications;
		this.schools = schools;
		this.branches = branches;
		this.settings = settings;
		this.staff = staff;
		this.clock = clock;
	}

	@Override
	public List<lk.drivehub.tenancy.StaffView> staffOf(UUID schoolId) {
		return staff.findBySchoolIdAndActiveTrueOrderByCreatedAtAscIdAsc(schoolId).stream()
			.sorted(java.util.Comparator.comparingInt(m -> ROLE_ORDER.indexOf(m.role())))
			.map(StaffMember::toView)
			.toList();
	}

	@Override
	public Optional<SchoolView> byId(UUID schoolId) {
		return schools.findById(schoolId).map(School::toView);
	}

	@Override
	public List<SchoolView> byIds(Collection<UUID> schoolIds) {
		return schools.findAllById(schoolIds).stream().map(School::toView).toList();
	}

	@Override
	public List<SchoolView> all() {
		return schools.findAllByOrderByCreatedAtAscIdAsc().stream().map(School::toView).toList();
	}

	@Override
	public lk.drivehub.tenancy.SchoolSettingsView settingsOf(UUID schoolId) {
		return settings.findById(schoolId).map(SchoolSettings::toView)
			.orElseThrow(() -> new lk.drivehub.shared.error.NotFoundException("school settings", schoolId));
	}

	@Override
	@Transactional
	public void lock(UUID schoolId) {
		schools.lockById(schoolId).orElseThrow(() -> new lk.drivehub.shared.error.NotFoundException("school", schoolId));
	}

	/** Allowed admin decisions: from status to the statuses it may move to. */
	private static final java.util.Map<String, java.util.Set<String>> TRANSITIONS = java.util.Map.of("pending",
			java.util.Set.of("active", "rejected"), "active", java.util.Set.of("suspended"), "suspended", java.util.Set.of("active"), "rejected",
			java.util.Set.of("active"));

	@Override
	@Transactional
	public String setStatus(UUID schoolId, String status) {
		if (!STATUSES.contains(status)) {
			throw new lk.drivehub.shared.error.InvalidParameterException("status", "Unknown school status.");
		}
		School school = schools.findById(schoolId).orElseThrow(() -> new lk.drivehub.shared.error.NotFoundException("school", schoolId));
		String from = school.status();
		if (from.equals(status)) {
			return from;
		}
		if (!TRANSITIONS.getOrDefault(from, java.util.Set.of()).contains(status)) {
			throw new lk.drivehub.shared.error.ConflictException("invalid-transition", "A " + from + " school can't be made " + status + ".");
		}
		school.changeStatus(status, clock.instant());
		return from;
	}

	@Override
	@Transactional
	public UUID apply(lk.drivehub.tenancy.SchoolApplication application) {
		return applications.apply(application);
	}

	@Override
	@Transactional
	public void recordPassRate(UUID schoolId, int percent) {
		schools.findById(schoolId).ifPresent(s -> s.setPassRate(Math.max(0, Math.min(100, percent))));
	}

	@Override
	@Transactional
	public void recordRating(UUID schoolId, java.math.BigDecimal rating, int reviewCount) {
		schools.findById(schoolId).ifPresent(s -> s.setRating(rating, reviewCount));
	}

	@Override
	public List<SchoolView> activeSchools() {
		return schools.findByStatusOrderByCreatedAtAscIdAsc(ACTIVE).stream().map(School::toView).toList();
	}

	@Override
	public Optional<SchoolView> activeBySlug(String slug) {
		return schools.findBySlugAndStatus(slug, ACTIVE).map(School::toView);
	}

	@Override
	public List<BranchView> branchesOf(Collection<UUID> schoolIds) {
		if (schoolIds.isEmpty()) {
			return List.of();
		}
		return branches.findBySchoolIdInOrderByCreatedAtAscIdAsc(schoolIds).stream().map(Branch::toView).toList();
	}
}
