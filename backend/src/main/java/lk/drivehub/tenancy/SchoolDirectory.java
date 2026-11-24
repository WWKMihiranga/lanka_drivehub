package lk.drivehub.tenancy;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Read access to schools and branches for other modules. */
public interface SchoolDirectory {

	/** Schools listed on the marketplace (status {@code active}), oldest on the platform first. */
	List<SchoolView> activeSchools();

	/** An active school by its public slug. Pending, suspended and rejected schools are not found. */
	Optional<SchoolView> activeBySlug(String slug);

	/** Branches of the given schools, in each school's display order. */
	List<BranchView> branchesOf(Collection<UUID> schoolIds);

	/** Any school, whatever its status (portals and admin). */
	Optional<SchoolView> byId(UUID schoolId);

	List<SchoolView> byIds(Collection<UUID> schoolIds);

	/** Every school, oldest first (platform admin). */
	List<SchoolView> all();

	SchoolSettingsView settingsOf(UUID schoolId);

	/**
	 * Locks the school row until the transaction ends. Serialises per-school counters such as the
	 * DMT monthly novice intake cap.
	 */
	void lock(UUID schoolId);

	/** Active staff, owner first. */
	List<StaffView> staffOf(UUID schoolId);

	/**
	 * Admin decision. Allowed: pending → active (approve) or rejected; active → suspended;
	 * suspended or rejected → active. Approving also marks the school verified. Returns the previous
	 * status (equal to {@code status} when nothing changed); 409 {@code invalid-transition} otherwise.
	 */
	String setStatus(UUID schoolId, String status);

	/** First-try DMT trial pass rate worked out from the school's own results (enough of them). */
	void recordPassRate(UUID schoolId, int percent);

	/** Average and count of the school's published reviews. */
	void recordRating(UUID schoolId, java.math.BigDecimal rating, int reviewCount);

	/** Creates a pending school with its first branch, default settings and the applicant as owner. Returns its id. */
	UUID apply(SchoolApplication application);
}
