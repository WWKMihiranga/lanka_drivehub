package lk.drivehub.enrolment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** Field names match the frontend's Enrolment type. */
public record EnrolmentView(UUID id, UUID studentId, UUID schoolId, UUID packageId, UUID instructorId, UUID branchId, String status,
		String stage, Instant createdAt, LocalDate medicalDate, LocalDate writtenDate, String writtenResult, int writtenAttempts,
		LocalDate permitDate, LocalDate trialDate, int trialAttempts, LocalDate licensedDate, BigDecimal total, BigDecimal paid,
		int lessonsTotal, Map<String, Integer> skills, String notes, String instructorPreference) {

	public BigDecimal balance() {
		return total.subtract(paid).max(BigDecimal.ZERO);
	}
}
