package lk.drivehub.platform.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.platform.LicenceRules;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.persistence.UuidBytes;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
class JdbcLicenceRules implements LicenceRules {

	private final JdbcTemplate jdbc;

	JdbcLicenceRules(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public int intValue(String key, UUID schoolId, VehicleClass cls, LocalDate on) {
		// Specificity: school+class (3) > school (2) > class (1) > default (0).
		List<BigDecimal> values = jdbc.queryForList("""
				SELECT rule_value FROM licence_rule
				WHERE rule_key = ? AND effective_from <= ?
				  AND (school_id IS NULL OR school_id = ?) AND (cls IS NULL OR cls = ?)
				ORDER BY (school_id IS NOT NULL) * 2 + (cls IS NOT NULL) DESC, effective_from DESC
				LIMIT 1""", BigDecimal.class, key, on, UuidBytes.of(schoolId), cls == null ? null : cls.name());
		if (values.isEmpty()) {
			throw new IllegalStateException("No licence rule '" + key + "' in effect on " + on);
		}
		return values.get(0).intValueExact();
	}

	@Override
	public Map<String, Number> defaults(LocalDate on) {
		Map<String, Number> out = new LinkedHashMap<>();
		jdbc.query("""
				SELECT rule_key, rule_value FROM licence_rule r
				WHERE school_id IS NULL AND cls IS NULL AND effective_from = (
				    SELECT MAX(effective_from) FROM licence_rule x
				    WHERE x.rule_key = r.rule_key AND x.school_id IS NULL AND x.cls IS NULL AND x.effective_from <= ?)
				ORDER BY rule_key""", rs -> {
			out.put(rs.getString(1), rs.getBigDecimal(2).stripTrailingZeros().intValue());
		}, on);
		return out;
	}
}
