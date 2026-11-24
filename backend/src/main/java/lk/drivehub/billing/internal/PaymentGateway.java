package lk.drivehub.billing.internal;

import lk.drivehub.billing.Billing;
import lk.drivehub.learners.StudentRecord;

/** Starts a payment with a provider. Exactly one gateway bean is active ({@code drivehub.payments.gateway}). */
interface PaymentGateway {

	String name();

	Billing.Checkout begin(Payment payment, StudentRecord payer, String merchantName);
}
