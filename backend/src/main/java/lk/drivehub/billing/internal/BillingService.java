package lk.drivehub.billing.internal;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import lk.drivehub.billing.Billing;
import lk.drivehub.billing.PaymentReceived;
import lk.drivehub.billing.PaymentRow;
import lk.drivehub.learners.Learners;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.Money;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.error.BusinessRuleException;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class BillingService implements Billing {

	static final Set<String> DESK_METHODS = Set.of("cash", "bank", "card", "lankaqr");
	static final Set<String> ONLINE_METHODS = Set.of("card", "lankaqr", "ezcash");
	private static final Set<String> RECEIVED = Set.of("paid", "refunded");

	private final InstalmentRepository instalments;
	private final PaymentRepository payments;
	private final AllocationRepository allocations;
	private final PaymentGateway gateway;
	private final Learners learners;
	private final SchoolDirectory schools;
	private final Notifier sms;
	private final lk.drivehub.shared.audit.AuditTrail audit;
	private final ApplicationEventPublisher events;
	private final BusinessZone zone;
	private final Clock clock;
	private final SecureRandom random = new SecureRandom();

	BillingService(InstalmentRepository instalments, PaymentRepository payments, AllocationRepository allocations, PaymentGateway gateway,
			Learners learners, SchoolDirectory schools, Notifier sms, ApplicationEventPublisher events, BusinessZone zone, Clock clock,
			lk.drivehub.shared.audit.AuditTrail audit) {
		this.audit = audit;
		this.instalments = instalments;
		this.payments = payments;
		this.allocations = allocations;
		this.gateway = gateway;
		this.learners = learners;
		this.schools = schools;
		this.sms = sms;
		this.events = events;
		this.zone = zone;
		this.clock = clock;
	}

	@Override
	public void openAccount(UUID enrolmentId, UUID schoolId, UUID studentId, List<InstalmentPlan> plan) {
		for (var p : plan) {
			if (p.amount().signum() > 0) {
				instalments.save(new Instalment(enrolmentId, schoolId, studentId, p.label(), p.amount(), p.dueDate()));
			}
		}
	}

	@Override
	public PaymentStart startOnlinePayment(UUID enrolmentId, UUID schoolId, UUID studentId, BigDecimal amount, String label) {
		instalments.lockByEnrolment(enrolmentId);
		checkAmount(enrolmentId, amount);
		Payment p = payments.save(new Payment(enrolmentId, schoolId, studentId, amount, "card", newRef(schoolId), label));
		var payer = learners.byId(studentId).orElseThrow(() -> new NotFoundException("student", studentId));
		String merchant = schools.byId(schoolId).map(s -> s.name()).orElse("DriveHub");
		return new PaymentStart(p.getId(), Money.forJson(amount), p.ref(), gateway.begin(p, payer, merchant));
	}

	@Override
	public String recordDeskPayment(UUID enrolmentId, UUID schoolId, UUID studentId, BigDecimal amount, String method, String label,
			UUID recordedBy) {
		if (!DESK_METHODS.contains(method)) {
			throw new InvalidParameterException("method", "method must be cash, bank, card or lankaqr.");
		}
		instalments.lockByEnrolment(enrolmentId);
		checkAmount(enrolmentId, amount);
		Payment p = payments.save(new Payment(enrolmentId, schoolId, studentId, amount, method, newRef(schoolId), label));
		settle(p, method, null, recordedBy);
		audit.record("payment.desk", "payment", p.getId(), schoolId, java.util.Map.of("amount", amount, "method", method, "ref", p.ref()));
		return p.ref();
	}

	/** Gateway (or local stand-in) confirmed the payment. Idempotent: a second call changes nothing. */
	PaymentReceived complete(UUID paymentId, String method, String gatewayRef) {
		Payment p = payments.findById(paymentId).orElseThrow(() -> new NotFoundException("payment", paymentId));
		if (!p.pending()) {
			return new PaymentReceived(p.getId(), p.enrolmentId(), p.schoolId(), p.studentId(), p.amount(), p.method(), p.ref());
		}
		if (!ONLINE_METHODS.contains(method)) {
			throw new InvalidParameterException("method", "method must be card, lankaqr or ezcash.");
		}
		instalments.lockByEnrolment(p.enrolmentId());
		if (p.amount().compareTo(outstanding(p.enrolmentId())) > 0) {
			// The balance changed since checkout started (e.g. paid at the desk meanwhile).
			p.failed();
			throw new BusinessRuleException("amount-over-balance", "This payment is more than the balance now due.");
		}
		return settle(p, method, gatewayRef, null);
	}

	void fail(UUID paymentId) {
		payments.findById(paymentId).filter(Payment::pending).ifPresent(Payment::failed);
	}

	Payment payment(UUID paymentId) {
		return payments.findById(paymentId).orElseThrow(() -> new NotFoundException("payment", paymentId));
	}

	@Override
	public void rebalance(UUID enrolmentId, UUID schoolId, UUID studentId, BigDecimal owed, LocalDate due) {
		var open = instalments.findByEnrolmentIdOrderByDueDateAscCreatedAtAsc(enrolmentId).stream().filter(i -> "due".equals(i.status()))
			.toList();
		Map<UUID, BigDecimal> paid = allocated(open);
		for (Instalment i : open) {
			BigDecimal part = paid.getOrDefault(i.getId(), BigDecimal.ZERO);
			if (part.signum() > 0) {
				i.closeAt(part);
			}
			else {
				i.cancel();
			}
		}
		if (owed.signum() > 0) {
			instalments.save(new Instalment(enrolmentId, schoolId, studentId, "Balance", owed, due));
		}
	}

	/**
	 * Refund or reverse a received payment (money given back, or a desk payment recorded by mistake).
	 * Owner or accountant. PayHere refunds are made in the PayHere portal; this records them. With
	 * {@code reopen} the amount is owed again (a new instalment due in 30 days); without it (the
	 * enrolment was cancelled) it isn't.
	 */
	PaymentRow refund(lk.drivehub.shared.security.CurrentUser user, UUID schoolId, UUID paymentId, String reason, boolean reopen) {
		user.requireSchool(schoolId, Set.of(lk.drivehub.shared.security.Role.SCHOOL_OWNER, lk.drivehub.shared.security.Role.ACCOUNTANT));
		Payment p = payments.findById(paymentId).filter(x -> x.schoolId().equals(schoolId)).orElseThrow(() -> new NotFoundException("payment", paymentId));
		if (!"paid".equals(p.status())) {
			throw new lk.drivehub.shared.error.ConflictException("not-refundable", "Only a received payment can be refunded.");
		}
		String why = reason == null ? "" : reason.strip();
		if (why.isEmpty() || why.length() > 200) {
			throw new InvalidParameterException("reason", "Say why (up to 200 characters), for example \u201cRecorded twice\u201d.");
		}
		p.refunded();
		if (reopen) {
			instalments.save(new Instalment(p.enrolmentId(), schoolId, p.studentId(), "Refunded " + p.ref(), p.amount(),
					zone.dateOf(clock.instant()).plusDays(30)));
		}
		events.publishEvent(new lk.drivehub.billing.PaymentRefunded(p.getId(), p.enrolmentId(), schoolId, p.amount(), p.ref()));
		audit.record("payment.refund", "payment", paymentId, schoolId, Map.of("ref", p.ref(), "amount", p.amount(), "reason", why, "reopen", reopen));
		return new PaymentRow(p.getId(), p.enrolmentId(), p.schoolId(), p.studentId(), Money.forJson(p.amount()), p.method(), p.paidAt(), p.status(),
				p.ref(), p.label());
	}

	@Override
	@Transactional(readOnly = true)
	public BigDecimal outstanding(UUID enrolmentId) {
		var open = instalments.findByEnrolmentIdOrderByDueDateAscCreatedAtAsc(enrolmentId).stream().filter(i -> "due".equals(i.status()))
			.toList();
		Map<UUID, BigDecimal> paid = allocated(open);
		return open.stream().map(i -> i.amount().subtract(paid.getOrDefault(i.getId(), BigDecimal.ZERO))).reduce(BigDecimal.ZERO,
				BigDecimal::add);
	}

	/** Owner of the enrolment's account (for "is this the caller's enrolment"). */
	@Transactional(readOnly = true)
	UUID studentOf(UUID enrolmentId) {
		return instalments.findByEnrolmentIdOrderByDueDateAscCreatedAtAsc(enrolmentId).stream().map(Instalment::studentId).findFirst()
			.orElseThrow(() -> new NotFoundException("enrolment", enrolmentId));
	}

	@Transactional(readOnly = true)
	UUID schoolOf(UUID enrolmentId) {
		return instalments.findByEnrolmentIdOrderByDueDateAscCreatedAtAsc(enrolmentId).stream().map(Instalment::schoolId).findFirst()
			.orElseThrow(() -> new NotFoundException("enrolment", enrolmentId));
	}

	@Override
	@Transactional(readOnly = true)
	public List<PaymentRow> rowsForSchool(UUID schoolId) {
		return rows(payments.findBySchoolIdAndStatusIn(schoolId, RECEIVED), instalments.findBySchoolIdAndStatus(schoolId, "due"));
	}

	@Override
	@Transactional(readOnly = true)
	public List<PaymentRow> rowsForEnrolments(Collection<UUID> enrolmentIds) {
		if (enrolmentIds.isEmpty()) {
			return List.of();
		}
		return rows(payments.findByEnrolmentIdInAndStatusIn(enrolmentIds, RECEIVED),
				instalments.findByEnrolmentIdInAndStatus(enrolmentIds, "due"));
	}

	/* ------------------------------------------------------------------ */

	private PaymentReceived settle(Payment p, String method, String gatewayRef, UUID recordedBy) {
		p.paid(method, gatewayRef, clock.instant(), recordedBy);
		var open = instalments.findByEnrolmentIdOrderByDueDateAscCreatedAtAsc(p.enrolmentId()).stream()
			.filter(i -> "due".equals(i.status())).toList();
		Map<UUID, BigDecimal> already = allocated(open);
		BigDecimal remaining = p.amount();
		List<Instalment> settled = new ArrayList<>();
		for (Instalment i : open) {
			if (remaining.signum() <= 0) {
				break;
			}
			BigDecimal unpaid = i.amount().subtract(already.getOrDefault(i.getId(), BigDecimal.ZERO));
			BigDecimal take = unpaid.min(remaining);
			if (take.signum() <= 0) {
				continue;
			}
			allocations.save(new Allocation(p.getId(), i.getId(), take));
			remaining = remaining.subtract(take);
			if (take.compareTo(unpaid) == 0) {
				i.markPaid();
				settled.add(i);
			}
		}
		// A payment that exactly settles one instalment takes its name ("Deposit", "Balance").
		if (settled.size() == 1 && settled.get(0).amount().compareTo(p.amount()) == 0) {
			p.relabel(settled.get(0).label());
		}
		var received = new PaymentReceived(p.getId(), p.enrolmentId(), p.schoolId(), p.studentId(), p.amount(), method, p.ref());
		events.publishEvent(received);
		receipt(p);
		return received;
	}

	private void receipt(Payment p) {
		learners.byId(p.studentId()).ifPresent(s -> {
			String school = schools.byId(p.schoolId()).map(x -> x.name()).orElse("your school");
			PhoneNumbers.normalizeMobile(s.phone()).ifPresent(phone -> sms.sms(Sms.to(phone, "payment.receipt").locale(s.language())
				.param("ref", p.ref()).param("amount", p.amount()).param("school", school).school(p.schoolId()).user(s.userId())));
		});
	}

	private void checkAmount(UUID enrolmentId, BigDecimal amount) {
		if (amount == null || amount.signum() <= 0) {
			throw new InvalidParameterException("amount", "Enter an amount above zero.");
		}
		BigDecimal open = outstanding(enrolmentId);
		if (amount.compareTo(open) > 0) {
			throw new BusinessRuleException("amount-over-balance", "That's more than the balance of Rs " + Money.forJson(open).toPlainString() + ".",
					Map.of("balance", Money.forJson(open)));
		}
	}

	private Map<UUID, BigDecimal> allocated(List<Instalment> list) {
		if (list.isEmpty()) {
			return Map.of();
		}
		Map<UUID, BigDecimal> sum = new HashMap<>();
		for (var a : allocations.findByKeyInstalmentIdIn(list.stream().map(Instalment::getId).toList())) {
			sum.merge(a.instalmentId(), a.amount(), BigDecimal::add);
		}
		return sum;
	}

	private List<PaymentRow> rows(List<Payment> received, List<Instalment> open) {
		LocalDate today = zone.dateOf(clock.instant());
		List<PaymentRow> out = new ArrayList<>();
		for (Payment p : received) {
			out.add(new PaymentRow(p.getId(), p.enrolmentId(), p.schoolId(), p.studentId(), Money.forJson(p.amount()), p.method(),
					p.paidAt(), p.status(), p.ref(), p.label()));
		}
		Map<UUID, BigDecimal> paid = allocated(open);
		for (Instalment i : open) {
			BigDecimal unpaid = i.amount().subtract(paid.getOrDefault(i.getId(), BigDecimal.ZERO));
			if (unpaid.signum() > 0) {
				out.add(new PaymentRow(i.getId(), i.enrolmentId(), i.schoolId(), i.studentId(), Money.forJson(unpaid), null,
						i.dueDate().atStartOfDay(zone.id()).toInstant(), i.dueDate().isBefore(today) ? "overdue" : "due", "—", i.label()));
			}
		}
		out.sort(Comparator.comparing(PaymentRow::date));
		return out;
	}

	private String newRef(UUID schoolId) {
		for (int attempt = 0; attempt < 10; attempt++) {
			String ref = "PH-" + (100000 + random.nextInt(900000));
			if (!payments.existsBySchoolIdAndRef(schoolId, ref)) {
				return ref;
			}
		}
		throw new IllegalStateException("Could not allocate a receipt number");
	}
}
