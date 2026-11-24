package lk.drivehub.billing.internal;

import java.math.BigDecimal;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "School")
@RestController
class DeskPaymentController {

	private final BillingService billing;

	DeskPaymentController(BillingService billing) {
		this.billing = billing;
	}

	@Operation(summary = "Record a payment taken at the desk (cash, bank transfer, card)")
	@PostMapping("/schools/{schoolId}/enrolments/{enrolmentId}/payments")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	Receipt record(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID enrolmentId,
			@Valid @RequestBody DeskPayment req) {
		user.requireSchool(schoolId, Role.OFFICE);
		if (!billing.schoolOf(enrolmentId).equals(schoolId)) {
			throw new NotFoundException("enrolment", enrolmentId);
		}
		String ref = billing.recordDeskPayment(enrolmentId, schoolId, billing.studentOf(enrolmentId), req.amount(), req.method(),
				req.label() == null ? "Payment at desk" : req.label(), user.userId());
		return new Receipt(ref);
	}

	@Operation(summary = "Refund or reverse a received payment (owner or accountant)")
	@PostMapping("/schools/{schoolId}/payments/{paymentId}/refund")
	@Transactional
	lk.drivehub.billing.PaymentRow refund(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID schoolId, @PathVariable UUID paymentId,
			@RequestBody Refund req) {
		return billing.refund(user, schoolId, paymentId, req.reason(), !Boolean.FALSE.equals(req.reopen()));
	}

	/** {@code reopen} (default true): the student owes the amount again. */
	record Refund(String reason, Boolean reopen) {
	}

	record DeskPayment(@NotNull @Positive BigDecimal amount, @NotBlank String method, String label) {
	}

	record Receipt(String ref) {
	}
}
