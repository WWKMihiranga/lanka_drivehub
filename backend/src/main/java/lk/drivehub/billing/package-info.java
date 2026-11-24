/**
 * Billing: what is owed (instalments), what was received (payments), how one settles the other
 * (allocations), and the payment gateway. Without PayHere credentials the {@code local} gateway
 * completes payments in-app, like the demo's checkout. Public API: {@link lk.drivehub.billing.Billing}.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Billing")
package lk.drivehub.billing;
