package lk.drivehub.billing.internal;

import java.util.Map;

import lk.drivehub.billing.Billing;
import lk.drivehub.learners.StudentRecord;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stand-in until PayHere merchant credentials exist (and for local development): the frontend's
 * checkout screen collects the method and calls {@code POST /me/payments/{id}/complete-local}.
 * No card data is taken. Never enable in production.
 */
@Component
@ConditionalOnProperty(name = "drivehub.payments.gateway", havingValue = "local", matchIfMissing = true)
class LocalGateway implements PaymentGateway {

	static final String NAME = "local";

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public Billing.Checkout begin(Payment payment, StudentRecord payer, String merchantName) {
		return new Billing.Checkout(NAME, null, Map.of());
	}
}
