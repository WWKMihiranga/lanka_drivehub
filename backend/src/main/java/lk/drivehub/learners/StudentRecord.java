package lk.drivehub.learners;

import java.time.LocalDate;
import java.util.UUID;

/** A student as other modules see it. {@code nicMasked} is the only NIC form that leaves this module. */
public record StudentRecord(UUID id, UUID userId, String name, String nicMasked, LocalDate dob, String phone, String email,
		String language, String gender, String town, GuardianRecord guardian) {

	/** Shown in place of details a student no longer shares with a school (or after deletion). */
	public static final String WITHHELD = "Not shared";

	/** What a school sees once the student withdrew consent: name and language only. */
	public StudentRecord withheld() {
		return new StudentRecord(id, userId, name, WITHHELD, null, WITHHELD, null, language, null, "", null);
	}

	public record GuardianRecord(String name, String phone, String relation) {
	}
}
