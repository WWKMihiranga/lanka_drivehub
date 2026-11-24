package lk.drivehub.learners.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.learners.PersonalData;
import lk.drivehub.shared.persistence.UuidBytes;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The {@code consent} table: one row per sharing period (granted_at to withdrawn_at). The current
 * choice for a (student, school) is the latest row; no row means the student was never asked,
 * which counts as sharing (the enrolment form grants it).
 */
@Component
class ConsentStore {

	private final JdbcTemplate jdbc;

	ConsentStore(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** student id -> currently sharing, for students that have a consent row with the school. */
	Map<UUID, Boolean> latestForSchool(Collection<UUID> studentIds, UUID schoolId) {
		if (studentIds.isEmpty()) {
			return Map.of();
		}
		List<Object> args = new ArrayList<>();
		args.add(UuidBytes.of(schoolId));
		studentIds.forEach(id -> args.add(UuidBytes.of(id)));
		String in = String.join(",", java.util.Collections.nCopies(studentIds.size(), "?"));
		Map<UUID, Boolean> out = new HashMap<>();
		jdbc.query("SELECT student_id, withdrawn_at IS NULL FROM consent WHERE school_id = ? AND student_id IN (" + in
				+ ") ORDER BY granted_at, id", rs -> {
					out.put(UuidBytes.from(rs.getBytes(1)), rs.getBoolean(2)); // later rows overwrite earlier ones
				}, args.toArray());
		return out;
	}

	/** school id -> currently sharing, in enrolment order. */
	Map<UUID, Boolean> latestOfStudent(UUID studentId) {
		Map<UUID, Boolean> out = new LinkedHashMap<>();
		jdbc.query("SELECT school_id, withdrawn_at IS NULL FROM consent WHERE student_id = ? ORDER BY granted_at, id",
				rs -> {
					out.put(UuidBytes.from(rs.getBytes(1)), rs.getBoolean(2));
				}, UuidBytes.of(studentId));
		return out;
	}

	List<PersonalData.Consent> historyOf(UUID studentId) {
		return jdbc.query("SELECT school_id, granted_at, withdrawn_at FROM consent WHERE student_id = ? ORDER BY granted_at, id",
				(rs, i) -> new PersonalData.Consent(UuidBytes.from(rs.getBytes(1)), rs.getTimestamp(2).toInstant(),
						rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant()), UuidBytes.of(studentId));
	}

	/** Returns true if the choice changed. */
	boolean set(UUID studentId, UUID schoolId, boolean share, Instant now) {
		Boolean current = latestOfStudent(studentId).get(schoolId);
		if (current == null) {
			throw new lk.drivehub.shared.error.NotFoundException("school", schoolId);
		}
		if (current == share) {
			return false;
		}
		if (share) {
			jdbc.update("INSERT INTO consent (id, student_id, school_id, granted_at) VALUES (?, ?, ?, ?)", UuidBytes.of(UUID.randomUUID()),
					UuidBytes.of(studentId), UuidBytes.of(schoolId), Timestamp.from(now));
		}
		else {
			jdbc.update("UPDATE consent SET withdrawn_at = ? WHERE student_id = ? AND school_id = ? AND withdrawn_at IS NULL", Timestamp.from(now),
					UuidBytes.of(studentId), UuidBytes.of(schoolId));
		}
		return true;
	}

	/** Account deletion: stop sharing everywhere. */
	void withdrawAll(UUID studentId, Instant now) {
		jdbc.update("UPDATE consent SET withdrawn_at = ? WHERE student_id = ? AND withdrawn_at IS NULL", Timestamp.from(now),
				UuidBytes.of(studentId));
	}
}
