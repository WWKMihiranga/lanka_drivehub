package lk.drivehub.tenancy.internal;

import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.error.ConflictException;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.shared.security.Role;
import lk.drivehub.shared.security.SchoolAccessChanged;
import lk.drivehub.tenancy.SchoolApplication;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** {@link lk.drivehub.tenancy.SchoolDirectory#apply}: validation and creation of a new school's records. */
@Component
class SchoolApplications {

	private final SchoolRepository schools;
	private final BranchRepository branches;
	private final StaffMemberRepository staff;
	private final JdbcTemplate jdbc;
	private final ApplicationEventPublisher events;
	private final AuditTrail audit;
	private final Clock clock;

	SchoolApplications(SchoolRepository schools, BranchRepository branches, StaffMemberRepository staff, JdbcTemplate jdbc,
			ApplicationEventPublisher events, AuditTrail audit, Clock clock) {
		this.schools = schools;
		this.branches = branches;
		this.staff = staff;
		this.jdbc = jdbc;
		this.events = events;
		this.audit = audit;
		this.clock = clock;
	}

	@Transactional
	UUID apply(SchoolApplication a) {
		String name = text(a.name(), 160, "name", "Enter the school's name as registered with the DMT.");
		String town = text(a.town(), 80, "town", "Enter the town.");
		String district = text(a.district(), 80, "district", "Enter the district.");
		String dmt = text(a.dmtReg(), 40, "dmtReg", "Enter the DMT registration number, for example DMT/WP/DS/0412.").toUpperCase(Locale.ROOT);
		if (schools.existsByDmtReg(dmt)) {
			throw new ConflictException("dmt-in-use", "A school with DMT registration " + dmt + " is already on DriveHub.");
		}
		String phone = PhoneNumbers.normalizeMobile(a.phone() == null ? "" : a.phone()).map(PhoneNumbers::display)
			.or(() -> landline(a.phone()))
			.orElseThrow(() -> new InvalidParameterException("phone", "Enter the school's phone number."));
		List<String> languages = a.languages() == null ? List.of() : a.languages().stream().distinct().toList();
		if (languages.isEmpty() || !Set.of("si", "ta", "en").containsAll(languages)) {
			throw new InvalidParameterException("languages", "Choose at least one teaching language.");
		}
		String owner = text(a.ownerName(), 120, "ownerName", "Enter your name.");
		var now = clock.instant();
		School school = schools.saveAndFlush(new School(slug(name), name, town, district, dmt, phone, monogram(name),
				Math.floorMod(name.hashCode(), 360), a.planId(), languages, now));
		UUID id = school.getId();
		jdbc.update("INSERT INTO school_settings (school_id, created_at, updated_at) VALUES (?, ?, ?)", UuidBytes.of(id), Timestamp.from(now),
				Timestamp.from(now));
		if (a.lat() == null || a.lon() == null || a.lat().doubleValue() < 5.7 || a.lat().doubleValue() > 10.0 || a.lon().doubleValue() < 79.4
				|| a.lon().doubleValue() > 82.0) {
			throw new InvalidParameterException("location", "Paste the map location from Google Maps, for example 6.8720, 79.8890.");
		}
		branches.save(new Branch(id, new Branch.Details(town + " (main)", text(a.branchAddress(), 200, "branchAddress", "Enter the address."), town,
				a.hours() == null ? "" : a.hours().strip(), a.lat().setScale(6, java.math.RoundingMode.HALF_UP),
				a.lon().setScale(6, java.math.RoundingMode.HALF_UP))));
		staff.save(new StaffMember(id, owner, a.ownerPhoneE164(), "owner"));
		events.publishEvent(SchoolAccessChanged.grant(id, Role.SCHOOL_OWNER, a.ownerPhoneE164(), owner, null));
		audit.record("school.apply", "school", id, id, Map.of("name", name, "dmtReg", dmt));
		return id;
	}

	/** "Lanka Drive Academy" -> "lanka-drive-academy", "-2" etc. when taken. */
	private String slug(String name) {
		String base = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
		if (base.isEmpty()) {
			base = "school";
		}
		base = base.length() > 70 ? base.substring(0, 70) : base;
		String slug = base;
		for (int n = 2; schools.existsBySlug(slug); n++) {
			slug = base + "-" + n;
		}
		return slug;
	}

	/** First letters of up to three words: "Lanka Drive Academy" -> "LDA". */
	static String monogram(String name) {
		StringBuilder m = new StringBuilder();
		for (String w : name.split("\\s+")) {
			if (!w.isEmpty() && Character.isLetterOrDigit(w.charAt(0)) && m.length() < 3) {
				m.append(Character.toUpperCase(w.charAt(0)));
			}
		}
		return m.isEmpty() ? "DS" : m.toString();
	}

	private static java.util.Optional<String> landline(String input) {
		String digits = input == null ? "" : input.replaceAll("[\\s()-]", "");
		return digits.matches("0\\d{9}") ? java.util.Optional.of(digits) : java.util.Optional.empty();
	}

	private static String text(String value, int max, String field, String message) {
		String v = value == null ? "" : value.strip().replaceAll("\\s+", " ");
		if (v.isEmpty() || v.length() > max) {
			throw new InvalidParameterException(field, message);
		}
		return v;
	}
}
