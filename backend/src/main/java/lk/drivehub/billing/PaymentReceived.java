package lk.drivehub.billing;

import java.math.BigDecimal;
import java.util.UUID;

/** Published synchronously when a payment is confirmed, inside the same transaction. */
public record PaymentReceived(UUID paymentId, UUID enrolmentId, UUID schoolId, UUID studentId, BigDecimal amount, String method,
		String ref) {
}
