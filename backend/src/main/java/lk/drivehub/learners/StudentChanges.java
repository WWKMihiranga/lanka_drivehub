package lk.drivehub.learners;

import java.time.LocalDate;

/**
 * Corrected details, from the school office (student file) or the student (profile). Null fields
 * stay as they are. {@code guardian} replaces the guardian; {@code removeGuardian} clears it.
 */
public record StudentChanges(String name, String nic, LocalDate dob, String phone, String language, String gender, String town,
		StudentRecord.GuardianRecord guardian, boolean removeGuardian) {

	/** What a student may change themselves: name, language and home town. */
	public static StudentChanges own(String name, String language, String town) {
		return new StudentChanges(name, null, null, null, language, null, town, null, false);
	}
}
