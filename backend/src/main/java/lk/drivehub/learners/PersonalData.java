package lk.drivehub.learners;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Everything the learners module holds about one student ("Download my data"). Includes the full NIC. */
public record PersonalData(UUID id, String name, String nic, LocalDate dob, String phone, String email, String language, String gender,
		String town, StudentRecord.GuardianRecord guardian, List<Consent> consents, List<Request> requests) {

	public record Consent(UUID schoolId, Instant grantedAt, Instant withdrawnAt) {
	}

	public record Request(String type, String status, Instant requestedAt, Instant dueAt, Instant completedAt) {
	}
}
