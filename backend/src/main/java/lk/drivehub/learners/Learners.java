package lk.drivehub.learners;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface Learners {

	/**
	 * The student with this phone number, or a new one. Existing profiles are reused (a person has
	 * one profile across schools) and are not overwritten. If {@code userId} is set the profile is
	 * linked to that account.
	 */
	UUID findOrCreate(NewStudent details);

	/** The full record (the student themself, or code that never shows it to a school). */
	Optional<StudentRecord> byId(UUID id);

	List<StudentRecord> byIds(Collection<UUID> ids);

	/**
	 * Students as a school may see them: where the student withdrew consent for that school, only
	 * name and language are left ({@link StudentRecord#withheld()}).
	 */
	List<StudentRecord> forSchool(Collection<UUID> ids, UUID schoolId);

	/** Locks the student row until the transaction ends (booking: one lesson at a time per student). */
	void lock(UUID studentId);

	/** Records that the student shares their details with the school (given on the enrolment form). */
	void grantConsent(UUID studentId, UUID schoolId);

	/** Whether the student currently shares their details with the school (true if never asked). */
	boolean sharesWith(UUID studentId, UUID schoolId);

	/** Current sharing choice per school the student has enrolled with. */
	Map<UUID, Boolean> sharingOf(UUID studentId);

	/** Profile, consent history and privacy requests, with the full NIC, for the student's own export. */
	PersonalData personalData(UUID studentId);

	/** Logs a completed "Download my data" request. */
	void recordExport(UUID studentId);

	/** When a pending account deletion will run, if one was requested. */
	Optional<Instant> deletionDue(UUID studentId);

	/**
	 * Applies corrected details (validated here; 400 with the field). The phone can only change while
	 * no account signs in with it; NICs stay unique. A guardian's mobile gets a read-only sign-in.
	 */
	StudentRecord update(java.util.UUID studentId, StudentChanges changes);
}
