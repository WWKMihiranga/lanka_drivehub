package lk.drivehub.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One line in a payments list (frontend type: Payment). Received payments have status
 * {@code paid} or {@code refunded}; open instalments are {@code due} or {@code overdue} (derived
 * from the due date in Asia/Colombo), with ref "—" and the unpaid amount.
 */
public record PaymentRow(UUID id, UUID enrolmentId, UUID schoolId, UUID studentId, BigDecimal amount, String method, Instant date,
		String status, String ref, String label) {
}
