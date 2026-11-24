package lk.drivehub.portal.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.billing.Billing;
import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.enrolment.Enrolments;
import lk.drivehub.learners.Learners;
import lk.drivehub.notifications.NotificationPrefs;
import lk.drivehub.scheduling.Calendar;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.tenancy.SchoolDirectory;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Download my data" (PDPA): one JSON file with everything DriveHub holds about the student,
 * across every school, including the full NIC. Each download is logged as a data request.
 */
@Tag(name = "Me")
@RestController
class DataExportController {

	private final Learners learners;
	private final Enrolments enrolments;
	private final Calendar calendar;
	private final Billing billing;
	private final SchoolDirectory schools;
	private final NotificationPrefs prefs;
	private final AuditTrail audit;
	private final BusinessZone zone;
	private final Clock clock;

	DataExportController(Learners learners, Enrolments enrolments, Calendar calendar, Billing billing, SchoolDirectory schools,
			NotificationPrefs prefs, AuditTrail audit, BusinessZone zone, Clock clock) {
		this.learners = learners;
		this.enrolments = enrolments;
		this.calendar = calendar;
		this.billing = billing;
		this.schools = schools;
		this.prefs = prefs;
		this.audit = audit;
		this.zone = zone;
		this.clock = clock;
	}

	@Operation(summary = "Download everything DriveHub holds about me (JSON file)")
	@GetMapping("/me/data-export")
	@Transactional
	ResponseEntity<Map<String, Object>> export(@AuthenticationPrincipal CurrentUser user) {
		UUID studentId = user.requireStudent();
		Instant now = clock.instant();
		List<EnrolmentView> mine = enrolments.ofStudent(studentId);
		Map<UUID, String> schoolNames = new LinkedHashMap<>();
		schools.byIds(mine.stream().map(EnrolmentView::schoolId).distinct().toList()).forEach(s -> schoolNames.put(s.id(), s.name()));
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("generatedAt", now);
		out.put("about", "Your DriveHub data under Sri Lanka's Personal Data Protection Act. Keep this file private: it contains your NIC.");
		out.put("profile", learners.personalData(studentId));
		out.put("schools", schoolNames);
		out.put("enrolments", mine);
		out.put("calendar", calendar.ofStudent(studentId, Instant.EPOCH, now.plus(java.time.Duration.ofDays(3650))));
		out.put("payments", billing.rowsForEnrolments(mine.stream().map(EnrolmentView::id).toList()));
		out.put("reminders", prefs.of(user.userId()));
		learners.recordExport(studentId);
		audit.record("data.export", "student", studentId, null, Map.of());
		String file = "drivehub-my-data-" + zone.dateOf(now) + ".json";
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file + "\"").body(out);
	}
}
