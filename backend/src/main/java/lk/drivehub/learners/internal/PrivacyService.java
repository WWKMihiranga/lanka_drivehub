package lk.drivehub.learners.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.identity.Memberships;
import lk.drivehub.notifications.NotificationPrefs;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.jobs.JobRunner;
import lk.drivehub.shared.jobs.ScheduledJob;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Profile page privacy: per-school sharing and "Delete my account". A deletion waits for
 * {@code drivehub.privacy.deletion-grace} (default 7 days, so a mistaken tap can be undone by
 * support), then this job erases the student's details and closes the account. Enrolments and
 * payments stay, because schools must keep them by law.
 */
@Service
class PrivacyService implements ScheduledJob {

	private final StudentRepository students;
	private final GuardianRepository guardians;
	private final ConsentStore consents;
	private final DataRequests requests;
	private final Memberships memberships;
	private final NotificationPrefs prefs;
	private final Notifier notifier;
	private final AuditTrail audit;
	private final TransactionTemplate tx;
	private final JobRunner runner;
	private final Duration grace;
	private final Clock clock;
	private final lk.drivehub.shared.config.BusinessZone zone;

	PrivacyService(lk.drivehub.shared.config.BusinessZone zone, StudentRepository students, GuardianRepository guardians, ConsentStore consents, DataRequests requests,
			Memberships memberships, NotificationPrefs prefs, Notifier notifier, AuditTrail audit, TransactionTemplate tx, JobRunner runner,
			@Value("${drivehub.privacy.deletion-grace:P7D}") Duration grace, Clock clock) {
		this.zone = zone;
		this.students = students;
		this.guardians = guardians;
		this.consents = consents;
		this.requests = requests;
		this.memberships = memberships;
		this.prefs = prefs;
		this.notifier = notifier;
		this.audit = audit;
		this.tx = tx;
		this.runner = runner;
		this.grace = grace;
		this.clock = clock;
	}

	@Transactional
	boolean setSharing(UUID studentId, UUID schoolId, boolean share) {
		boolean changed = consents.set(studentId, schoolId, share, clock.instant());
		if (changed) {
			audit.record(share ? "consent.grant" : "consent.withdraw", "student", studentId, schoolId, Map.of());
		}
		return changed;
	}

	/** Idempotent: a second tap returns the deletion already scheduled. */
	@Transactional
	Instant requestDeletion(UUID studentId) {
		Student s = students.lockById(studentId).orElseThrow(() -> new NotFoundException("student", studentId));
		var pending = requests.pendingDeletion(studentId);
		if (pending.isPresent()) {
			return pending.get();
		}
		Instant now = clock.instant();
		Instant due = now.plus(grace);
		requests.requestDeletion(studentId, now, due);
		audit.record("account.delete-requested", "student", studentId, null, Map.of("dueAt", due.toString()));
		var r = s.toRecord(null);
		PhoneNumbers.normalizeMobile(r.phone()).ifPresent(phone -> notifier.sms(Sms.to(phone, "privacy.delete-received").locale(s.language())
			.param("date", zone.dateOf(due)).user(r.userId()).dedupe("delete-received:" + studentId)));
		return due;
	}

	@Override
	public String name() {
		return "account-deletion";
	}

	@Scheduled(cron = "0 20 * * * *", zone = "${drivehub.zone}")
	void scheduled() {
		runner.run(this);
	}

	@Override
	public int run(Instant now) {
		int done = 0;
		while (true) {
			Integer n = tx.execute(status -> eraseBatch(now));
			if (n == null || n == 0) {
				return done;
			}
			done += n;
		}
	}

	private int eraseBatch(Instant now) {
		var due = requests.lockDue(now, 20);
		for (var d : due) {
			Student s = students.lockById(d.studentId()).orElse(null);
			if (s != null && !s.anonymised()) {
				var r = s.toRecord(null);
				UUID userId = r.userId();
				PhoneNumbers.normalizeMobile(r.phone()).ifPresent(phone -> notifier.sms(Sms.to(phone, "privacy.deleted").locale(s.language())));
				consents.withdrawAll(s.getId(), now);
				guardians.findById(s.getId()).ifPresent(guardians::delete);
				s.anonymise(now);
				if (userId != null) {
					prefs.forget(userId);
					memberships.closeAccount(userId);
				}
				audit.record("account.deleted", "student", s.getId(), null, Map.of("requestId", d.id().toString()));
			}
			requests.complete(d.id(), now);
		}
		students.flush();
		return due.size();
	}
}
