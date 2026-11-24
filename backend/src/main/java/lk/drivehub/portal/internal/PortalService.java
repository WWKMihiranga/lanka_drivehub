package lk.drivehub.portal.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lk.drivehub.billing.Billing;
import lk.drivehub.catalogue.PackageDirectory;
import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.enrolment.Enrolments;
import lk.drivehub.fleet.Fleet;
import lk.drivehub.instructors.InstructorDirectory;
import lk.drivehub.learners.Learners;
import lk.drivehub.learners.StudentRecord;
import lk.drivehub.platform.Leads;
import lk.drivehub.platform.PlanDirectory;
import lk.drivehub.scheduling.Calendar;
import lk.drivehub.scheduling.EventView;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Grant;
import lk.drivehub.shared.security.Role;
import lk.drivehub.tenancy.SchoolDirectory;
import lk.drivehub.tenancy.SchoolView;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class PortalService {

	/** Calendar window sent to portals: 13 weeks back (reports, history) to 17 weeks ahead. */
	static final Duration BACK = Duration.ofDays(91);
	static final Duration AHEAD = Duration.ofDays(119);

	private final SchoolDirectory schools;
	private final PlanDirectory plans;
	private final InstructorDirectory instructors;
	private final lk.drivehub.catalogue.Reviews reviews;
	private final Fleet fleet;
	private final PackageDirectory packages;
	private final Learners learners;
	private final Enrolments enrolments;
	private final Calendar calendar;
	private final Billing billing;
	private final Leads leads;
	private final lk.drivehub.shared.config.BusinessZone zone;
	private final Clock clock;
	private final lk.drivehub.platform.LicenceRules rules;
	private final lk.drivehub.notifications.NotificationPrefs prefs;
	private final lk.drivehub.notifications.SmsUsage smsUsage;

	PortalService(SchoolDirectory schools, PlanDirectory plans, InstructorDirectory instructors, Fleet fleet, PackageDirectory packages,
			Learners learners, Enrolments enrolments, Calendar calendar, Billing billing, Leads leads, lk.drivehub.shared.config.BusinessZone zone,
			Clock clock, lk.drivehub.platform.LicenceRules rules, lk.drivehub.notifications.NotificationPrefs prefs,
			lk.drivehub.notifications.SmsUsage smsUsage, lk.drivehub.catalogue.Reviews reviews) {
		this.reviews = reviews;
		this.rules = rules;
		this.prefs = prefs;
		this.smsUsage = smsUsage;
		this.schools = schools;
		this.plans = plans;
		this.instructors = instructors;
		this.fleet = fleet;
		this.packages = packages;
		this.learners = learners;
		this.enrolments = enrolments;
		this.calendar = calendar;
		this.billing = billing;
		this.leads = leads;
		this.zone = zone;
		this.clock = clock;
	}

	/** Student app: their enrolments at every school, and only their own records. A guardian sees their child's, read-only. */
	PortalData student(CurrentUser user) {
		UUID studentId = user.requireStudentOrGuardian();
		List<EnrolmentView> mine = enrolments.ofStudent(studentId);
		Set<UUID> schoolIds = mine.stream().map(EnrolmentView::schoolId).collect(Collectors.toCollection(LinkedHashSet::new));
		Instant now = clock.instant();
		List<EventView> events = calendar.ofStudent(studentId, now.minus(BACK), now.plus(AHEAD));
		return new PortalData(schoolsOf(schoolIds), schools.branchesOf(schoolIds),
				schoolIds.stream().flatMap(id -> instructors.publicProfilesOf(id).stream())
					.map(i -> new PortalData.Instructor(i.id(), i.schoolId(), i.branchId(), i.name(), i.gender(), i.languages(), i.classes(), null,
							null, i.rating(), i.years(), null))
					.toList(),
				schoolIds.stream().flatMap(id -> fleet.ofSchool(id).stream()).toList(), packages.ofSchools(schoolIds),
				students(List.of(studentId)), mine, events, billing.rowsForEnrolments(mine.stream().map(EnrolmentView::id).toList()),
				List.copyOf(reviews.ofEnrolments(mine.stream().map(EnrolmentView::id).toList())), List.of(), List.of())
			.withLicenceRules(licenceRules())
			.withPrivacy(new PortalData.Privacy(learners.sharingOf(studentId), prefs.of(user.userId()).sms(),
					learners.deletionDue(studentId).orElse(null)));
	}

	/** School portal: everything of one tenant, nothing of any other. */
	PortalData school(CurrentUser user, UUID schoolId) {
		user.requireSchool(schoolId, Role.OFFICE);
		SchoolView school = schools.byId(schoolId).orElseThrow(() -> new NotFoundException("school", schoolId));
		List<EnrolmentView> all = enrolments.ofSchool(schoolId);
		Instant now = clock.instant();
		var rules = schools.settingsOf(schoolId);
		return new PortalData(schoolsOf(List.of(school.id())), schools.branchesOf(List.of(schoolId)), fullInstructors(schoolId, true),
				fleet.ofSchool(schoolId), packages.ofSchools(List.of(schoolId)),
				studentsFor(schoolId, all.stream().map(EnrolmentView::studentId).toList()), all,
				calendar.ofSchool(schoolId, now.minus(BACK), now.plus(AHEAD)), billing.rowsForSchool(schoolId), List.of(), List.of(), List.of())
			.withLicenceRules(licenceRules())
			.withSchoolExtras(new PortalData.Settings(rules.cancelCutoffHours(), rules.depositPercent(), lk.drivehub.shared.domain.Money.forJson(rules.bookingBalanceLimit()),
						rules.lessonMinutes(), rules.maxInstalments()),
				roster(schoolId), instructors.leaveOf(schoolId, zone.dateOf(now)));
	}

	/** Instructor app: their lessons, the students and enrolments those involve, and the school's fleet. */
	PortalData instructor(CurrentUser user) {
		Grant g = user.requireInstructor();
		UUID schoolId = g.schoolId();
		Instant now = clock.instant();
		List<EventView> events = calendar.ofInstructor(g.instructorId(), now.minus(BACK), now.plus(AHEAD));
		Set<UUID> enrolmentIds = Stream.concat(enrolments.ofInstructor(g.instructorId()).stream().map(EnrolmentView::id),
				events.stream().map(EventView::enrolmentId).filter(java.util.Objects::nonNull)).collect(Collectors.toCollection(LinkedHashSet::new));
		List<EnrolmentView> ens = enrolments.byIds(enrolmentIds).stream().filter(e -> e.schoolId().equals(schoolId)).toList();
		Set<UUID> studentIds = Stream.concat(ens.stream().map(EnrolmentView::studentId),
				events.stream().map(EventView::studentId).filter(java.util.Objects::nonNull)).collect(Collectors.toCollection(LinkedHashSet::new));
		return new PortalData(schoolsOf(List.of(schoolId)), schools.branchesOf(List.of(schoolId)), fullInstructors(schoolId),
				fleet.ofSchool(schoolId), packages.ofSchools(List.of(schoolId)), studentsFor(schoolId, studentIds), ens, events, List.of(),
				List.of(), List.of(), List.of()).withLicenceRules(licenceRules());
	}

	/** Platform admin: all schools, enrolment counts (no student details) and leads. */
	PortalData admin(CurrentUser user) {
		user.requireAdmin();
		Map<UUID, String> planCodes = plans.codesById();
		List<PortalData.School> all = schools.all().stream().map(s -> school(s, planCodes)).toList();
		List<SchoolView> views = schools.all();
		return new PortalData(all, List.of(), List.of(), List.of(), List.of(), List.of(), enrolments.all(), List.of(), List.of(), List.of(),
				leads.all(), List.of()).withLicenceRules(licenceRules()).withAdmin(planRows(), platform(views));
	}

	/* ------------------------------ admin figures ------------------------------ */

	private List<PortalData.Plan> planRows() {
		return plans.all().stream().map(p -> new PortalData.Plan(p.code(), p.name(), lk.drivehub.shared.domain.Money.forJson(p.price()),
				p.maxStudents() == null ? 0 : p.maxStudents(), p.smsPerMonth(), p.maxBranches() == null ? 0 : p.maxBranches())).toList();
	}

	/** Live = active now and approved by then (a school suspended later doesn't count in past months). */
	private PortalData.Platform platform(List<SchoolView> all) {
		Instant now = clock.instant();
		var today = zone.dateOf(now);
		List<SchoolView> live = all.stream().filter(s -> "active".equals(s.status()) && s.approvedAt() != null).toList();
		Instant monthStart = today.withDayOfMonth(1).atStartOfDay(zone.id()).toInstant();
		long atMonthStart = live.stream().filter(s -> s.approvedAt().isBefore(monthStart)).count();
		Integer delta = atMonthStart == 0 ? null : (int) Math.round((live.size() - atMonthStart) * 100.0 / atMonthStart);
		List<PortalData.Bar> growth = new ArrayList<>();
		for (int back = 5; back >= 0; back--) {
			var month = java.time.YearMonth.from(today).minusMonths(back);
			Instant end = back == 0 ? now : month.plusMonths(1).atDay(1).atStartOfDay(zone.id()).toInstant();
			int n = (int) live.stream().filter(s -> !s.approvedAt().isAfter(end)).count();
			growth.add(new PortalData.Bar(month.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH), n));
		}
		Map<UUID, lk.drivehub.platform.PlanView> planById = plans.all().stream()
			.collect(Collectors.toMap(lk.drivehub.platform.PlanView::id, p -> p));
		long allowance = live.stream().map(s -> planById.get(s.planId())).filter(java.util.Objects::nonNull)
			.mapToLong(lk.drivehub.platform.PlanView::smsPerMonth).sum();
		return new PortalData.Platform(delta, smsUsage.sentBetween(monthStart, now.plusSeconds(1)), allowance, growth);
	}

	private Map<String, Number> licenceRules() {
		return rules.defaults(zone.dateOf(clock.instant()));
	}

	/** Students as this school may see them (details withheld where consent was withdrawn). */
	private List<PortalData.Student> studentsFor(UUID schoolId, Collection<UUID> ids) {
		return learners.forSchool(new LinkedHashSet<>(ids), schoolId).stream().map(PortalService::student).toList();
	}

	/* ------------------------------------------------------------------ */

	private List<PortalData.Instructor> fullInstructors(UUID schoolId) {
		return fullInstructors(schoolId, false);
	}

	/** {@code withPhone}: the school office sees instructors' mobile numbers (to edit them); colleagues in the app don't. */
	private List<PortalData.Instructor> fullInstructors(UUID schoolId, boolean withPhone) {
		return instructors.ofSchool(schoolId).stream()
			.map(i -> new PortalData.Instructor(i.id(), i.schoolId(), i.branchId(), i.name(), i.gender(), i.languages(), i.classes(),
					i.licenceNo(), i.licenceExpiry(), i.rating(), i.years(), withPhone ? lk.drivehub.shared.domain.PhoneNumbers.display(i.phone()) : null))
			.toList();
	}

	/**
	 * Settings page "Staff and roles": office staff from the roster, then every active instructor (the
	 * Instructors page is where they are managed, so the two lists can't disagree).
	 */
	private List<lk.drivehub.tenancy.StaffView> roster(UUID schoolId) {
		var office = schools.staffOf(schoolId).stream().filter(s -> !"instructor".equals(s.role()));
		var teachers = instructors.ofSchool(schoolId).stream()
			.map(i -> new lk.drivehub.tenancy.StaffView(i.id(), i.name(), "instructor", lk.drivehub.shared.domain.PhoneNumbers.display(i.phone()),
					i.phone() != null));
		return Stream.concat(office, teachers).toList();
	}

	private List<PortalData.School> schoolsOf(Collection<UUID> ids) {
		Map<UUID, String> planCodes = plans.codesById();
		Map<UUID, SchoolView> byId = schools.byIds(ids).stream().collect(Collectors.toMap(SchoolView::id, s -> s));
		List<PortalData.School> out = new ArrayList<>();
		for (UUID id : ids) {
			SchoolView s = byId.get(id);
			if (s != null) {
				out.add(school(s, planCodes));
			}
		}
		return out;
	}

	private static PortalData.School school(SchoolView s, Map<UUID, String> planCodes) {
		return new PortalData.School(s.id(), s.slug(), s.name(), s.tagline(), s.about(), s.town(), s.district(), s.dmtReg(), s.verified(),
				s.status(), s.rating(), s.reviewCount(), s.passRate(), s.yearsActive(), s.languages(), s.classes(), s.femaleInstructors(),
				s.phone(), s.monogram(), s.hue(), s.photos(), planCodes.get(s.planId()), s.appliedAt());
	}

	private List<PortalData.Student> students(Collection<UUID> ids) {
		return learners.byIds(new LinkedHashSet<>(ids)).stream().map(PortalService::student).toList();
	}

	private static PortalData.Student student(StudentRecord s) {
		return new PortalData.Student(s.id(), s.name(), s.nicMasked(), s.dob(), s.phone(), s.email(), s.language(), s.gender(), s.town(),
				s.guardian() == null ? null : new PortalData.Guardian(s.guardian().name(), s.guardian().phone(), s.guardian().relation()));
	}
}
