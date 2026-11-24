package lk.drivehub.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface Billing {

	record InstalmentPlan(String label, BigDecimal amount, LocalDate dueDate) {
	}

	/** How the browser should take the payment: {@code local} (complete in-app) or {@code payhere} (post a form). */
	record Checkout(String mode, String actionUrl, Map<String, String> fields) {
	}

	record PaymentStart(UUID paymentId, BigDecimal amount, String ref, Checkout checkout) {
	}

	/** Creates the enrolment's instalments (deposit, balance...). */
	void openAccount(UUID enrolmentId, UUID schoolId, UUID studentId, List<InstalmentPlan> plan);

	/** A pending online payment for the student; completed by the gateway (or the local stand-in). */
	PaymentStart startOnlinePayment(UUID enrolmentId, UUID schoolId, UUID studentId, BigDecimal amount, String label);

	/** Cash, bank transfer or card at the desk: paid immediately. Returns the receipt number. */
	String recordDeskPayment(UUID enrolmentId, UUID schoolId, UUID studentId, BigDecimal amount, String method, String label,
			UUID recordedBy);

	/** Unpaid amount across the enrolment's open instalments. */
	BigDecimal outstanding(UUID enrolmentId);

	/** Rows in the frontend's Payment shape: received payments plus open instalments (due / overdue). */
	List<PaymentRow> rowsForSchool(UUID schoolId);

	List<PaymentRow> rowsForEnrolments(Collection<UUID> enrolmentIds);

	/**
	 * The enrolment's plan changed (new package, cancelled): every open instalment closes (a partly
	 * paid one keeps what was paid) and, if {@code owed} is above zero, one "Balance" instalment of
	 * that amount is due on {@code due}.
	 */
	void rebalance(UUID enrolmentId, UUID schoolId, UUID studentId, BigDecimal owed, LocalDate due);
}
