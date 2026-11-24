package lk.drivehub.enrolment.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import lk.drivehub.billing.Billing;
import lk.drivehub.billing.Billing.InstalmentPlan;
import lk.drivehub.billing.PaymentReceived;
import lk.drivehub.catalogue.PackageDirectory;
import lk.drivehub.catalogue.PackageView;
import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.enrolment.Enrolments;
import lk.drivehub.identity.Memberships;
import lk.drivehub.instructors.InstructorDirectory;
import lk.drivehub.instructors.InstructorView;
import lk.drivehub.learners.Learners;
import lk.drivehub.learners.NewStudent;
import lk.drivehub.learners.StudentRecord.GuardianRecord;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.platform.LicenceRules;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.Money;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.error.BusinessRuleException;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.error.UnauthorizedException;
import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;
import lk.drivehub.tenancy.SchoolDirectory;
import lk.drivehub.tenancy.SchoolView;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

@Service
@Transactional
class EnrolmentService implements Enrolments {

	static final List<String> STAGES = List.of("medical", "written", "permit", "training", "trial", "licensed");
	private static final Pattern NIC = Pattern.compile("^(\\d{9}[vVxX]|\\d{12})$");

	record OnlineEnrolment(String schoolSlug, UUID packageId, String name, String nic, LocalDate dob, String language,
			String instructorPreference, String town, String guardianName, String guardianPhone, boolean consent) {
	}

	record WalkIn(String name, String phone, String nic, LocalDate dob, UUID packageId, BigDecimal deposit, String method) {
	}

	record Started(UUID enrolmentId, UUID studentId, BigDecimal deposit, Billing.PaymentStart payment) {
	}

	private final EnrolmentRepository enrolments;
	private final SchoolDirectory schools;
	private final PackageDirectory packages;
	private final InstructorDirectory instructors;
	private final Learners learners;
	private final Memberships memberships;
	private final Billing billing;
	private final LicenceRules rules;
	private final Notifier sms;
	private final JdbcTemplate jdbc;
	private final JsonMapper json;
	private final BusinessZone zone;
	private final Clock clock;
	private final org.springframework.context.ApplicationEventPublisher events;
	private final lk.drivehub.shared.audit.AuditTrail audit;

	EnrolmentService(EnrolmentRepository enrolments, SchoolDirectory schools, PackageDirectory packages, InstructorDirectory instructors,
			Learners learners, Memberships memberships, Billing billing, LicenceRules rules, Notifier sms, JdbcTemplate jdbc, JsonMapper json,
			BusinessZone zone, Clock clock, org.springframework.context.ApplicationEventPublisher events, lk.drivehub.shared.audit.AuditTrail audit) {
		this.events = events;
		this.audit = audit;
		this.enrolments = enrolments;
		this.schools = schools;
		this.packages = packages;
		this.instructors = instructors;
		this.learners = learners;
		this.memberships = memberships;
		this.billing = billing;
		this.rules = rules;
		this.sms = sms;
		this.jdbc = jdbc;
		this.json = json;
		this.zone = zone;
		this.clock = clock;
	}

	/* --------------------------- online (marketplace) --------------------------- */

	/**
	 * The signed-in learner (they verified their phone in the previous step) enrols. The enrolment
	 * is {@code pending} until the deposit is paid.
	 */
	Started enrolOnline(CurrentUser user, OnlineEnrolment r) {
		String phone = memberships.phoneOf(user.userId())
			.orElseThrow(() -> new UnauthorizedException("phone-not-verified", "Verify your mobile number first."));
		SchoolView school = schools.activeBySlug(r.schoolSlug()).orElseThrow(() -> new NotFoundException("school", r.schoolSlug()));
		PackageView pkg = packageOf(school.id(), r.packageId(), true);
		LocalDate today = today();

		// Same checks as the enrolment form, so the API can't be used to skip them.
		if (r.name() == null || r.name().strip().split("\\s+").length < 2) {
			throw new InvalidParameterException("name", "Enter your full name as on your NIC.");
		}
		if (r.nic() == null || !NIC.matcher(r.nic().replaceAll("\\s", "")).matches()) {
			throw new InvalidParameterException("nic", "Use 9 digits + V/X, or the new 12-digit NIC.");
		}
		if (r.dob() == null) {
			throw new InvalidParameterException("dob", "Enter your date of birth.");
		}
		int age = Period.between(r.dob(), today).getYears();
		if (age < rules.intValue(LicenceRules.MIN_AGE_WRITTEN, school.id(), pkg.cls(), today)) {
			throw new BusinessRuleException("too-young", "You must be 17 or older to register for the written test.");
		}
		GuardianRecord guardian = null;
		if (age < 18) {
			String gPhone = PhoneNumbers.normalizeMobile(r.guardianPhone()).orElse(null);
			if (r.guardianName() == null || r.guardianName().isBlank() || gPhone == null) {
				throw new InvalidParameterException("guardianName", "A parent or guardian is required for students under 18.");
			}
			guardian = new GuardianRecord(r.guardianName().strip(), gPhone, "Guardian");
		}
		if (!r.consent()) {
			throw new InvalidParameterException("consent", "Please agree so the school can see your details.");
		}
		String language = r.language() != null && List.of("en", "si", "ta").contains(r.language()) ? r.language() : "si";
		String preference = "female".equals(r.instructorPreference()) ? "female" : "any";

		checkIntake(school.id(), pkg);
		UUID studentId = learners.findOrCreate(new NewStudent(r.name().strip(), r.nic(), r.dob(), phone, null, language, null,
				r.town() == null || r.town().isBlank() ? school.town() : r.town().strip(), guardian, user.userId()));
		Enrolment e = create(studentId, school, pkg, preference, "pending", "online", today);
		learners.grantConsent(studentId, school.id());

		var settings = schools.settingsOf(school.id());
		BigDecimal deposit = deposit(pkg.price(), settings.depositPercent(), settings.depositRoundTo());
		billing.openAccount(e.getId(), school.id(), studentId, List.of(new InstalmentPlan("Deposit", deposit, today),
				new InstalmentPlan("Balance", pkg.price().subtract(deposit), today.plusDays(30))));
		Billing.PaymentStart payment = null;
		if (deposit.signum() > 0) {
			payment = billing.startOnlinePayment(e.getId(), school.id(), studentId, deposit, "Deposit");
		}
		else {
			e.addPaid(BigDecimal.ZERO); // nothing to pay up front: active straight away
		}
		return new Started(e.getId(), studentId, Money.forJson(deposit), payment);
	}

	/* ------------------------------ walk-in (desk) ------------------------------ */

	Started enrolWalkIn(CurrentUser user, UUID schoolId, WalkIn r) {
		user.requireSchool(schoolId, Role.OFFICE);
		SchoolView school = schools.byId(schoolId).orElseThrow(() -> new NotFoundException("school", schoolId));
		if (r.name() == null || r.name().strip().length() <= 3) {
			throw new InvalidParameterException("name", "Enter the student's full name.");
		}
		String phone = PhoneNumbers.normalizeMobile(r.phone())
			.orElseThrow(() -> new InvalidParameterException("phone", "Enter a Sri Lankan mobile number, e.g. 077 123 4567."));
		if (r.nic() != null && !r.nic().isBlank() && !NIC.matcher(r.nic().replaceAll("\\s", "")).matches()) {
			throw new InvalidParameterException("nic", "Use 9 digits + V/X, or the new 12-digit NIC.");
		}
		PackageView pkg = packageOf(schoolId, r.packageId(), false);
		BigDecimal deposit = r.deposit() == null ? BigDecimal.ZERO : r.deposit();
		if (deposit.signum() < 0 || deposit.compareTo(pkg.price()) > 0) {
			throw new InvalidParameterException("deposit", "The deposit must be between 0 and the package price.");
		}
		LocalDate today = today();
		checkIntake(schoolId, pkg);
		UUID userId = memberships.userIdForPhone(phone).orElse(null);
		UUID studentId = learners.findOrCreate(new NewStudent(r.name().strip(), r.nic(), r.dob(), phone, null, "si", null, school.town(), null,
				userId));
		Enrolment e = create(studentId, school, pkg, "any", "active", "desk", today);
		learners.grantConsent(studentId, schoolId);
		billing.openAccount(e.getId(), schoolId, studentId, List.of(new InstalmentPlan("Deposit", deposit, today),
				new InstalmentPlan("Balance", pkg.price().subtract(deposit), today.plusDays(30))));
		if (deposit.signum() > 0) {
			billing.recordDeskPayment(e.getId(), schoolId, studentId, deposit, r.method() == null ? "cash" : r.method(), "Deposit",
					user.userId());
		}
		sms.sms(Sms.to(phone, "enrolment.invite").locale("si").param("school", school.name()).school(schoolId));
		return new Started(e.getId(), studentId, Money.forJson(deposit), null);
	}

	/* ------------------------------- licence journey ------------------------------- */

	EnrolmentView advanceStage(CurrentUser user, UUID schoolId, UUID enrolmentId, String to) {
		user.requireSchool(schoolId, Role.OFFICE);
		Enrolment e = enrolments.findById(enrolmentId).filter(x -> x.schoolId().equals(schoolId))
			.orElseThrow(() -> new NotFoundException("enrolment", enrolmentId));
		int at = STAGES.indexOf(e.stage());
		if (at < 0 || at == STAGES.size() - 1 || !STAGES.get(at + 1).equals(to)) {
			throw new BusinessRuleException("stage-out-of-order", "A student moves one stage at a time (" + e.stage() + " to "
					+ (at + 1 < STAGES.size() ? STAGES.get(at + 1) : "done") + ").");
		}
		String from = e.stage();
		Map<String, Object> patch = e.advance(to, today());
		jdbc.update("""
				INSERT INTO stage_transition (id, enrolment_id, from_stage, to_stage, payload, by_user_id, transitioned_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)""", UuidBytes.of(UUID.randomUUID()), UuidBytes.of(enrolmentId), from, to,
				json.writeValueAsString(patch), UuidBytes.of(user.userId()), Timestamp.from(clock.instant()));
		return e.toView();
	}

	/* ------------------------------- changes by the office ------------------------------- */

	/**
	 * Student file "Change instructor": the instructor new lessons are booked with. Lessons already
	 * booked keep their instructor (the office moves or cancels them on the calendar).
	 */
	EnrolmentView changeInstructor(CurrentUser user, UUID schoolId, UUID enrolmentId, UUID instructorId) {
		user.requireSchool(schoolId, Role.OFFICE);
		Enrolment e = open(schoolId, enrolmentId);
		InstructorView ins = instructorId == null ? null : instructors.byId(instructorId).filter(i -> i.schoolId().equals(schoolId) && i.active())
			.orElse(null);
		if (ins == null) {
			throw new InvalidParameterException("instructorId", "Choose one of your instructors.");
		}
		PackageView pkg = packages.byId(e.packageId()).orElseThrow(() -> new NotFoundException("package", e.packageId()));
		if (!ins.classes().contains(pkg.cls())) {
			throw new BusinessRuleException("instructor-class", ins.name() + " doesn't teach this class.", Map.of());
		}
		e.assignInstructor(ins.id(), ins.branchId());
		audit.record("enrolment.instructor", "enrolment", enrolmentId, schoolId, Map.of("instructor", ins.name()));
		return e.toView();
	}

	/**
	 * Student file "Change package": the new package's price is the new total and its lessons the new
	 * allowance. What was paid stays paid; the rest is one balance due in 30 days. If the current
	 * instructor doesn't teach the new class, one who does is assigned.
	 */
	EnrolmentView changePackage(CurrentUser user, UUID schoolId, UUID enrolmentId, UUID packageId) {
		user.requireSchool(schoolId, Role.OFFICE);
		Enrolment e = open(schoolId, enrolmentId);
		PackageView pkg = packageId == null ? null : packages.byId(packageId).filter(p -> p.schoolId().equals(schoolId)).orElse(null);
		if (pkg == null) {
			throw new InvalidParameterException("packageId", "Choose one of your packages.");
		}
		if (pkg.id().equals(e.packageId())) {
			return e.toView();
		}
		if (pkg.price().compareTo(e.paid()) < 0) {
			throw new BusinessRuleException("package-below-paid", "The student has already paid more than this package costs. Refund the difference first.",
					Map.of());
		}
		boolean teaches = instructors.byId(e.instructorId()).filter(i -> i.active() && i.classes().contains(pkg.cls())).isPresent();
		if (!teaches) {
			InstructorView next = instructors.assign(schoolId, pkg.cls(), "female".equals(e.toView().instructorPreference()))
				.filter(i -> i.classes().contains(pkg.cls()))
				.orElseThrow(() -> new BusinessRuleException("no-instructor", "None of your instructors teaches this class yet.", Map.of()));
			e.assignInstructor(next.id(), next.branchId());
		}
		e.changePackage(pkg.id(), pkg.price(), pkg.lessons());
		billing.rebalance(enrolmentId, schoolId, e.studentId(), pkg.price().subtract(e.paid()), today().plusDays(30));
		audit.record("enrolment.package", "enrolment", enrolmentId, schoolId, Map.of("package", pkg.name(), "total", pkg.price()));
		return e.toView();
	}

	/**
	 * Student file "Cancel enrolment": nothing more is owed and upcoming lessons and appointments are
	 * cancelled. Money already paid stays recorded; refund it from the payments list if it is returned.
	 */
	EnrolmentView cancel(CurrentUser user, UUID schoolId, UUID enrolmentId, String reason) {
		user.requireSchool(schoolId, Role.OFFICE);
		Enrolment e = open(schoolId, enrolmentId);
		String why = reason == null ? "" : reason.strip();
		if (why.isEmpty() || why.length() > 200) {
			throw new InvalidParameterException("reason", "Say why (up to 200 characters), for example \u201cMoved abroad\u201d.");
		}
		e.cancel(why);
		billing.rebalance(enrolmentId, schoolId, e.studentId(), java.math.BigDecimal.ZERO, today());
		events.publishEvent(new lk.drivehub.enrolment.EnrolmentCancelled(enrolmentId, schoolId, e.studentId()));
		audit.record("enrolment.cancel", "enrolment", enrolmentId, schoolId, Map.of("reason", why));
		return e.toView();
	}

	private Enrolment open(UUID schoolId, UUID enrolmentId) {
		Enrolment e = enrolments.findById(enrolmentId).filter(x -> x.schoolId().equals(schoolId))
			.orElseThrow(() -> new NotFoundException("enrolment", enrolmentId));
		if (!Set.of("active", "pending").contains(e.status())) {
			throw new lk.drivehub.shared.error.ConflictException("enrolment-closed", "This enrolment is " + e.status() + ".");
		}
		return e;
	}

	/** Below this many trial results the school's own (imported) pass rate is kept. */
	static final int PASS_RATE_MIN_RESULTS = 10;

	@Override
	public EnrolmentView recordResult(UUID enrolmentId, String test, boolean passed, LocalDate on, UUID byUser) {
		Enrolment e = enrolments.findById(enrolmentId).orElseThrow(() -> new NotFoundException("enrolment", enrolmentId));
		String need = switch (String.valueOf(test)) {
			case "written" -> "written";
			case "trial" -> "trial";
			default -> throw new InvalidParameterException("test", "test must be written or trial.");
		};
		if (!need.equals(e.stage())) {
			throw new BusinessRuleException("stage-out-of-order", "This student isn't at the " + need + " stage (they are at " + e.stage() + ").");
		}
		String from = e.stage();
		Map<String, Object> patch;
		if (passed) {
			patch = e.advance("written".equals(need) ? "permit" : "licensed", on);
		}
		else {
			if ("written".equals(need)) {
				e.failWritten(on);
			}
			else {
				e.failTrial(on);
			}
			patch = Map.of("result", "fail", "test", need, "on", on.toString());
		}
		jdbc.update("""
				INSERT INTO stage_transition (id, enrolment_id, from_stage, to_stage, payload, by_user_id, transitioned_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)""", UuidBytes.of(UUID.randomUUID()), UuidBytes.of(enrolmentId), from, e.stage(),
				json.writeValueAsString(patch), UuidBytes.of(byUser), Timestamp.from(clock.instant()));
		if ("trial".equals(need)) {
			enrolments.flush();
			Object[] stats = enrolments.trialStats(e.schoolId()).get(0);
			long sat = ((Number) stats[0]).longValue();
			long first = stats[1] == null ? 0 : ((Number) stats[1]).longValue();
			if (sat >= PASS_RATE_MIN_RESULTS) {
				schools.recordPassRate(e.schoolId(), (int) Math.round(100.0 * first / sat));
			}
		}
		return e.toView();
	}

	@Override
	public void trialBooked(UUID enrolmentId, LocalDate on) {
		enrolments.findById(enrolmentId).ifPresent(e -> e.bookTrial(on));
	}

	/** Student file "Record written test fail" / "Record trial fail" (and passes), without a calendar entry. */
	EnrolmentView result(CurrentUser user, UUID schoolId, UUID enrolmentId, String test, boolean passed) {
		user.requireSchool(schoolId, Role.OFFICE);
		open(schoolId, enrolmentId);
		return recordResult(enrolmentId, test, passed, today(), user.userId());
	}

	@EventListener
	void onPaymentRefunded(lk.drivehub.billing.PaymentRefunded p) {
		enrolments.findById(p.enrolmentId()).ifPresent(e -> e.subtractPaid(p.amount()));
	}

	/** Money in: keep the enrolment's paid total in step and activate a pending (online) enrolment. */
	@EventListener
	void onPaymentReceived(PaymentReceived p) {
		enrolments.findById(p.enrolmentId()).ifPresent(e -> e.addPaid(p.amount()));
	}

	/* ------------------------------- Enrolments API ------------------------------- */

	@Override
	@Transactional(readOnly = true)
	public Optional<EnrolmentView> byId(UUID enrolmentId) {
		return enrolments.findById(enrolmentId).map(Enrolment::toView);
	}

	@Override
	@Transactional(readOnly = true)
	public List<EnrolmentView> byIds(Collection<UUID> ids) {
		return enrolments.findAllById(ids).stream().map(Enrolment::toView).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public List<EnrolmentView> ofSchool(UUID schoolId) {
		return enrolments.findBySchoolIdOrderByCreatedAtAsc(schoolId).stream().map(Enrolment::toView).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public List<EnrolmentView> ofStudent(UUID studentId) {
		return enrolments.findByStudentIdOrderByCreatedAtAsc(studentId).stream().map(Enrolment::toView).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public List<EnrolmentView> ofInstructor(UUID instructorId) {
		return enrolments.findByInstructorIdOrderByCreatedAtAsc(instructorId).stream().map(Enrolment::toView).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public List<EnrolmentView> all() {
		return enrolments.findAllByOrderByCreatedAtAsc().stream().map(Enrolment::toView).toList();
	}

	@Override
	public void rateSkills(UUID enrolmentId, Map<String, Integer> skills) {
		for (var entry : skills.entrySet()) {
			if (!SKILL_KEYS.contains(entry.getKey()) || entry.getValue() == null || entry.getValue() < 0 || entry.getValue() > 5) {
				throw new InvalidParameterException("skills", "Each skill is rated 0 to 5.");
			}
		}
		enrolments.findById(enrolmentId).orElseThrow(() -> new NotFoundException("enrolment", enrolmentId)).setSkills(skills);
	}

	/* ------------------------------------------------------------------ */

	private Enrolment create(UUID studentId, SchoolView school, PackageView pkg, String preference, String status, String channel,
			LocalDate today) {
		InstructorView instructor = instructors.assign(school.id(), pkg.cls(), "female".equals(preference))
			.orElseThrow(() -> new BusinessRuleException("no-instructor", "This school has no instructor for that course yet."));
		return enrolments.save(new Enrolment(studentId, school.id(), pkg.id(), instructor.id(), instructor.branchId(), preference, status,
				channel, today, pkg.price(), pkg.lessons()));
	}

	/** DMT cap on new learners per school per calendar month (Asia/Colombo). Serialised per school. */
	private void checkIntake(UUID schoolId, PackageView pkg) {
		schools.lock(schoolId);
		LocalDate today = today();
		ZonedDateTime from = today.withDayOfMonth(1).atStartOfDay(zone.id());
		long count = enrolments.intake(schoolId, from.toInstant(), from.plusMonths(1).toInstant());
		int cap = rules.intValue(LicenceRules.NOVICE_MONTHLY_CAP, schoolId, pkg.cls(), today);
		if (count >= cap) {
			throw new BusinessRuleException("intake-cap-reached", "This school has reached its " + cap
					+ " new learners for this month. Try again next month.", Map.of("cap", cap, "intake", count));
		}
	}

	private PackageView packageOf(UUID schoolId, UUID packageId, boolean mustBeVisible) {
		return packages.byId(packageId).filter(p -> p.schoolId().equals(schoolId)).filter(p -> !mustBeVisible || p.visible())
			.orElseThrow(() -> new NotFoundException("package", packageId));
	}

	/** Same as the enrolment page: price × percent, rounded to the nearest 500 (half up). */
	static BigDecimal deposit(BigDecimal price, int percent, BigDecimal roundTo) {
		BigDecimal raw = price.multiply(BigDecimal.valueOf(percent)).divide(BigDecimal.valueOf(100));
		BigDecimal rounded = raw.divide(roundTo, 0, RoundingMode.HALF_UP).multiply(roundTo);
		return rounded.min(price);
	}

	private LocalDate today() {
		return zone.dateOf(clock.instant());
	}
}
