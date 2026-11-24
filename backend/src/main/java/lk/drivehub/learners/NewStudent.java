package lk.drivehub.learners;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Details collected at enrolment. {@code phone} is E.164; {@code nic} is the raw NIC (or null),
 * {@code gender} may be null.
 */
public record NewStudent(String name, String nic, LocalDate dob, String phone, String email, String language, String gender,
		String town, StudentRecord.GuardianRecord guardian, UUID userId) {
}
