package lk.drivehub.platform.internal;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.platform.LicenceRules;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin "Subscription plans" and "Licence rule library" pages. */
@Service
class PlatformAdminService {

	/** The Plans page's fields; 0 means unlimited, as the page says. */
	record PlanForm(String code, String name, BigDecimal price, int students, int sms, int branches) {
	}

	/** Allowed range per rule, so a typo can't make every learner's permit expire tomorrow. */
	static final Map<String, int[]> RULE_RANGES = Map.of(LicenceRules.MEDICAL_VALID_MONTHS, new int[] { 1, 60 },
			LicenceRules.PERMIT_VALID_MONTHS, new int[] { 1, 60 }, LicenceRules.MIN_WAIT_AFTER_PERMIT_MONTHS, new int[] { 0, 24 },
			LicenceRules.MIN_AGE_TRIAL, new int[] { 16, 25 }, LicenceRules.MIN_AGE_WRITTEN, new int[] { 15, 25 },
			LicenceRules.WRITTEN_RETAKE_FEE, new int[] { 0, 100_000 }, LicenceRules.MAX_WRITTEN_ATTEMPTS, new int[] { 1, 10 },
			LicenceRules.NOVICE_MONTHLY_CAP, new int[] { 1, 1_000 });

	private final PlanRepository plans;
	private final LicenceRules rules;
	private final JdbcTemplate jdbc;
	private final AuditTrail audit;
	private final BusinessZone zone;
	private final Clock clock;

	private final SalesLeadRepository leads;

	PlatformAdminService(PlanRepository plans, LicenceRules rules, JdbcTemplate jdbc, AuditTrail audit, BusinessZone zone, Clock clock,
			SalesLeadRepository leads) {
		this.leads = leads;
		this.plans = plans;
		this.rules = rules;
		this.jdbc = jdbc;
		this.audit = audit;
		this.zone = zone;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	List<PlanForm> plans() {
		return plans.findAll().stream().sorted(java.util.Comparator.comparing(Plan::price)).map(PlatformAdminService::form).toList();
	}

	@Transactional
	List<PlanForm> savePlans(List<PlanForm> forms) {
		Map<String, Plan> byCode = new LinkedHashMap<>();
		plans.findAll().forEach(p -> byCode.put(p.code(), p));
		for (PlanForm f : forms) {
			Plan p = byCode.get(f.code());
			if (p == null) {
				throw new NotFoundException("plan", f.code());
			}
			if (f.name() == null || f.name().isBlank() || f.name().strip().length() > 60) {
				throw new InvalidParameterException("name", "Give each plan a name (up to 60 characters).");
			}
			check("price", f.price() == null ? -1 : f.price().doubleValue(), 0, 10_000_000);
			check("students", f.students(), 0, 1_000_000);
			check("sms", f.sms(), 0, 1_000_000);
			check("branches", f.branches(), 0, 1_000);
			PlanForm before = form(p);
			p.update(f.name().strip(), f.price(), unlimited(f.students()), f.sms(), unlimited(f.branches()));
			PlanForm after = form(p);
			if (!before.equals(after)) {
				audit.record("plan.update", "plan", f.code(), null, Map.of("before", before, "after", after));
			}
		}
		plans.flush();
		return plans();
	}

	@Transactional(readOnly = true)
	Map<String, Number> licenceRules() {
		return rules.defaults(today());
	}

	/**
	 * New platform defaults take effect today. History is kept: each change is a new row with
	 * {@code effective_from = today} (a second change on the same day replaces that day's row).
	 */
	@Transactional
	Map<String, Number> saveLicenceRules(Map<String, Integer> values) {
		LocalDate today = today();
		Map<String, Number> current = rules.defaults(today);
		Instant now = clock.instant();
		for (var e : values.entrySet()) {
			int[] range = RULE_RANGES.get(e.getKey());
			if (range == null) {
				throw new InvalidParameterException(e.getKey(), "Unknown licence rule.");
			}
			Integer v = e.getValue();
			if (v == null || v < range[0] || v > range[1]) {
				throw new InvalidParameterException(e.getKey(), "Must be between " + range[0] + " and " + range[1] + ".");
			}
			Number old = current.get(e.getKey());
			if (old != null && old.intValue() == v) {
				continue;
			}
			int updated = jdbc.update("""
					UPDATE licence_rule SET rule_value = ?, updated_at = ?, version = version + 1
					WHERE rule_key = ? AND school_id IS NULL AND cls IS NULL AND effective_from = ?""", v, Timestamp.from(now), e.getKey(),
					Date.valueOf(today));
			if (updated == 0) {
				jdbc.update("""
						INSERT INTO licence_rule (id, rule_key, rule_value, cls, school_id, effective_from, created_at, updated_at)
						VALUES (?, ?, ?, NULL, NULL, ?, ?, ?)""", lk.drivehub.shared.persistence.UuidBytes.of(UUID.randomUUID()), e.getKey(), v,
						Date.valueOf(today), Timestamp.from(now), Timestamp.from(now));
			}
			audit.record("licence-rule.update", "licence_rule", e.getKey(), null, Map.of("from", old == null ? "none" : old, "to", v,
					"effectiveFrom", today.toString()));
		}
		return rules.defaults(today);
	}

	/* ---- one school's exceptions to the rule library ---- */

	record SchoolRule(String key, int platformDefault, Integer override) {
	}

	/** Each rule's platform default and this school's own value (null = follows the default). */
	@Transactional(readOnly = true)
	List<SchoolRule> schoolRules(UUID schoolId) {
		LocalDate today = today();
		Map<String, Number> defaults = rules.defaults(today);
		Map<String, Integer> own = new java.util.HashMap<>();
		jdbc.query("""
				SELECT rule_key, rule_value FROM licence_rule r
				WHERE school_id = ? AND cls IS NULL AND effective_from = (
				    SELECT MAX(effective_from) FROM licence_rule x
				    WHERE x.rule_key = r.rule_key AND x.school_id = r.school_id AND x.cls IS NULL AND x.effective_from <= ?)""",
				rs -> {
					own.put(rs.getString(1), rs.getBigDecimal(2).intValue());
				}, lk.drivehub.shared.persistence.UuidBytes.of(schoolId), Date.valueOf(today));
		return defaults.entrySet().stream().map(e -> new SchoolRule(e.getKey(), e.getValue().intValue(), own.get(e.getKey()))).toList();
	}

	/**
	 * Sets (value) or removes (null) the school's own value for each rule, effective today. Used for a
	 * school the DMT has allowed a different monthly intake, for example.
	 */
	@Transactional
	List<SchoolRule> saveSchoolRules(UUID schoolId, Map<String, Integer> values) {
		LocalDate today = today();
		Instant now = clock.instant();
		byte[] school = lk.drivehub.shared.persistence.UuidBytes.of(schoolId);
		for (var e : values.entrySet()) {
			int[] range = RULE_RANGES.get(e.getKey());
			if (range == null) {
				throw new InvalidParameterException(e.getKey(), "Unknown licence rule.");
			}
			Integer v = e.getValue();
			if (v == null) {
				int removed = jdbc.update("DELETE FROM licence_rule WHERE rule_key = ? AND school_id = ? AND cls IS NULL", e.getKey(), school);
				if (removed > 0) {
					audit.record("licence-rule.school", "licence_rule", e.getKey(), schoolId, Map.of("to", "default"));
				}
				continue;
			}
			if (v < range[0] || v > range[1]) {
				throw new InvalidParameterException(e.getKey(), "Must be between " + range[0] + " and " + range[1] + ".");
			}
			int updated = jdbc.update("""
					UPDATE licence_rule SET rule_value = ?, updated_at = ?, version = version + 1
					WHERE rule_key = ? AND school_id = ? AND cls IS NULL AND effective_from = ?""", v, Timestamp.from(now), e.getKey(), school,
					Date.valueOf(today));
			if (updated == 0) {
				jdbc.update("""
						INSERT INTO licence_rule (id, rule_key, rule_value, cls, school_id, effective_from, created_at, updated_at)
						VALUES (?, ?, ?, NULL, ?, ?, ?, ?)""", lk.drivehub.shared.persistence.UuidBytes.of(UUID.randomUUID()), e.getKey(), v, school,
						Date.valueOf(today), Timestamp.from(now), Timestamp.from(now));
			}
			audit.record("licence-rule.school", "licence_rule", e.getKey(), schoolId, Map.of("to", v, "effectiveFrom", today.toString()));
		}
		return schoolRules(schoolId);
	}

	/* ---- leads ---- */

	static final java.util.Set<String> LEAD_STATUSES = java.util.Set.of("new", "contacted", "converted", "closed");

	@Transactional
	lk.drivehub.platform.LeadView followUpLead(UUID leadId, String status, String note) {
		if (!LEAD_STATUSES.contains(String.valueOf(status))) {
			throw new InvalidParameterException("status", "Choose new, contacted, converted or closed.");
		}
		String n = note == null || note.isBlank() ? null : note.strip();
		if (n != null && n.length() > 500) {
			throw new InvalidParameterException("note", "Keep the note under 500 characters.");
		}
		SalesLead lead = leads.findById(leadId).orElseThrow(() -> new lk.drivehub.shared.error.NotFoundException("lead", leadId));
		lead.followUp(status, n);
		audit.record("lead.follow-up", "lead", leadId, null, Map.of("status", status));
		return lead.toView();
	}

	private LocalDate today() {
		return zone.dateOf(clock.instant());
	}

	private static PlanForm form(Plan p) {
		var v = p.toView();
		return new PlanForm(v.code(), v.name(), lk.drivehub.shared.domain.Money.forJson(v.price()), orZero(v.maxStudents()), v.smsPerMonth(),
				orZero(v.maxBranches()));
	}

	private static int orZero(Integer n) {
		return n == null ? 0 : n;
	}

	private static Integer unlimited(int n) {
		return n == 0 ? null : n;
	}

	private static void check(String field, double v, double min, double max) {
		if (v < min || v > max) {
			throw new InvalidParameterException(field, "Must be between " + (long) min + " and " + (long) max + ".");
		}
	}
}
