package lk.drivehub.billing.internal;

import java.math.BigDecimal;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import lk.drivehub.billing.Billing;
import lk.drivehub.shared.error.ForbiddenException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Student pays an instalment online. */
@Tag(name = "Student")
@RestController
class PaymentController {

	private final BillingService billing;
	private final PaymentGateway gateway;

	PaymentController(BillingService billing, PaymentGateway gateway) {
		this.billing = billing;
		this.gateway = gateway;
	}

	@Operation(summary = "Start paying part of my balance; returns how to check out")
	@PostMapping("/me/payments")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	Billing.PaymentStart start(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody StartPayment req) {
		UUID studentId = user.requireStudent();
		if (!billing.studentOf(req.enrolmentId()).equals(studentId)) {
			throw new NotFoundException("enrolment", req.enrolmentId());
		}
		return billing.startOnlinePayment(req.enrolmentId(), billing.schoolOf(req.enrolmentId()), studentId, req.amount(),
				req.label() == null ? "Instalment" : req.label());
	}

	@Operation(summary = "Local gateway only: confirm the in-app checkout (no PayHere credentials yet)")
	@PostMapping("/me/payments/{paymentId}/complete-local")
	@Transactional
	Completed completeLocal(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID paymentId,
			@Valid @RequestBody CompleteLocal req) {
		if (!LocalGateway.NAME.equals(gateway.name())) {
			throw new ForbiddenException("Payments go through PayHere in this environment.");
		}
		Payment p = billing.payment(paymentId);
		if (!p.studentId().equals(user.requireStudent())) {
			throw new NotFoundException("payment", paymentId);
		}
		var received = billing.complete(paymentId, req.method(), "LOCAL-" + paymentId);
		return new Completed(received.paymentId(), received.ref(), received.amount());
	}

	record StartPayment(@NotNull UUID enrolmentId, @NotNull @Positive BigDecimal amount, String label) {
	}

	record CompleteLocal(@NotBlank String method) {
	}

	record Completed(UUID paymentId, String ref, BigDecimal amount) {
	}
}
