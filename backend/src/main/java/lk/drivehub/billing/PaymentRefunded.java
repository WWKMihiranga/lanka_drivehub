package lk.drivehub.billing;

import java.math.BigDecimal;
import java.util.UUID;

/** Published synchronously when the school refunds or reverses a payment, inside the same transaction. */
public record PaymentRefunded(UUID paymentId, UUID enrolmentId, UUID schoolId, BigDecimal amount, String ref) {
}
