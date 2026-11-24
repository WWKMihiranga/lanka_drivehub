package lk.drivehub.notifications.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import lk.drivehub.platform.PlanDirectory;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.tenancy.SchoolDirectory;
import lk.drivehub.tenancy.SchoolView;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * A school's monthly SMS allowance comes from its plan ({@code plan.sms_per_month}, 0 = unlimited).
 * Everything sent for the school this month (Asia/Colombo) counts; only reminders and staff-sent
 * messages are held back once it is used up. Codes and receipts always go.
 */
@Component
class SmsAllowance {

	private final SchoolDirectory schools;
	private final PlanDirectory plans;
	private final JdbcTemplate jdbc;
	private final BusinessZone zone;

	SmsAllowance(SchoolDirectory schools, PlanDirectory plans, JdbcTemplate jdbc, BusinessZone zone) {
		this.schools = schools;
		this.plans = plans;
		this.jdbc = jdbc;
		this.zone = zone;
	}

	boolean exhausted(UUID schoolId, Instant now) {
		int allowance = schools.byId(schoolId).map(SchoolView::planId).flatMap(plans::byId).map(p -> p.smsPerMonth()).orElse(0);
		if (allowance <= 0) {
			return false;
		}
		return usedThisMonth(schoolId, now) >= allowance;
	}

	long usedThisMonth(UUID schoolId, Instant now) {
		Instant monthStart = zone.dateOf(now).withDayOfMonth(1).atStartOfDay(zone.id()).toInstant();
		Long n = jdbc.queryForObject("""
				SELECT COUNT(*) FROM notification_outbox
				WHERE school_id = ? AND created_at >= ? AND channel = 'sms' AND status IN ('queued', 'sent')""", Long.class,
				UuidBytes.of(schoolId), Timestamp.from(monthStart));
		return n == null ? 0 : n;
	}
}
