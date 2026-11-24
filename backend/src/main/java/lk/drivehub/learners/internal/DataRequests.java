package lk.drivehub.learners.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.learners.PersonalData;
import lk.drivehub.shared.persistence.UuidBytes;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** The {@code data_request} table: "Download my data" (logged when served) and "Delete my account". */
@Component
class DataRequests {

	record Due(UUID id, UUID studentId) {
	}

	private final JdbcTemplate jdbc;
	private final Clock clock;

	DataRequests(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	List<PersonalData.Request> of(UUID studentId) {
		return jdbc.query("""
				SELECT request_type, status, requested_at, due_at, completed_at FROM data_request
				WHERE student_id = ? ORDER BY requested_at, id""", (rs, i) -> new PersonalData.Request(rs.getString(1), rs.getString(2),
				rs.getTimestamp(3).toInstant(), instant(rs.getTimestamp(4)), instant(rs.getTimestamp(5))), UuidBytes.of(studentId));
	}

	void recordExport(UUID studentId) {
		var now = Timestamp.from(clock.instant());
		jdbc.update("""
				INSERT INTO data_request (id, student_id, request_type, status, requested_at, completed_at)
				VALUES (?, ?, 'export', 'completed', ?, ?)""", UuidBytes.of(UUID.randomUUID()), UuidBytes.of(studentId), now, now);
	}

	Optional<Instant> pendingDeletion(UUID studentId) {
		return jdbc.query("""
				SELECT due_at FROM data_request WHERE student_id = ? AND request_type = 'delete' AND status = 'received'
				ORDER BY requested_at LIMIT 1""", (rs, i) -> rs.getTimestamp(1).toInstant(), UuidBytes.of(studentId)).stream().findFirst();
	}

	void requestDeletion(UUID studentId, Instant now, Instant due) {
		jdbc.update("""
				INSERT INTO data_request (id, student_id, request_type, status, requested_at, due_at)
				VALUES (?, ?, 'delete', 'received', ?, ?)""", UuidBytes.of(UUID.randomUUID()), UuidBytes.of(studentId), Timestamp.from(now),
				Timestamp.from(due));
	}

	/** Due deletions, locked so two instances never erase the same account at once. */
	List<Due> lockDue(Instant now, int limit) {
		return jdbc.query("""
				SELECT id, student_id FROM data_request
				WHERE request_type = 'delete' AND status = 'received' AND due_at <= ?
				ORDER BY due_at LIMIT ? FOR UPDATE SKIP LOCKED""", (rs, i) -> new Due(UuidBytes.from(rs.getBytes(1)), UuidBytes.from(rs.getBytes(2))),
				Timestamp.from(now), limit);
	}

	void complete(UUID requestId, Instant now) {
		jdbc.update("UPDATE data_request SET status = 'completed', completed_at = ? WHERE id = ?", Timestamp.from(now), UuidBytes.of(requestId));
	}

	private static Instant instant(Timestamp t) {
		return t == null ? null : t.toInstant();
	}
}
