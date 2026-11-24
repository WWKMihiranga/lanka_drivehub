package lk.drivehub.shared.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.web.RequestIdFilter;

import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Append-only record of who changed what ({@code audit_log}). Call it inside the transaction that
 * makes the change, so the entry exists exactly when the change does. The actor is the signed-in
 * user of the current request; jobs are recorded with no actor ("system").
 */
@Component
public class AuditTrail {

	public record Entry(Instant at, UUID actorId, String actorName, UUID schoolId, String action, String targetType, String targetId,
			String details, String requestId) {
	}

	private final JdbcTemplate jdbc;
	private final JsonMapper json;
	private final Clock clock;

	AuditTrail(JdbcTemplate jdbc, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
	}

	public void record(String action, String targetType, Object targetId, UUID schoolId, Map<String, ?> details) {
		CurrentUser actor = currentUser();
		jdbc.update("""
				INSERT INTO audit_log (id, at, actor_id, actor_name, school_id, action, target_type, target_id, details, request_id)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", UuidBytes.of(UUID.randomUUID()), Timestamp.from(clock.instant()),
				actor == null ? null : UuidBytes.of(actor.userId()), actor == null ? "system" : actor.name(), UuidBytes.of(schoolId), action,
				targetType, targetId == null ? null : targetId.toString(), details == null || details.isEmpty() ? null : json.writeValueAsString(details),
				MDC.get(RequestIdFilter.MDC_KEY));
	}

	/** Newest first; {@code schoolId} null = every school and platform-level entries. */
	public List<Entry> recent(UUID schoolId, int limit) {
		List<Object> args = new ArrayList<>();
		String where = "";
		if (schoolId != null) {
			where = "WHERE school_id = ? ";
			args.add(UuidBytes.of(schoolId));
		}
		args.add(Math.max(1, Math.min(limit, 500)));
		return jdbc.query("SELECT at, actor_id, actor_name, school_id, action, target_type, target_id, details, request_id FROM audit_log "
				+ where + "ORDER BY at DESC, id DESC LIMIT ?", (rs, i) -> new Entry(rs.getTimestamp(1).toInstant(), UuidBytes.from(rs.getBytes(2)),
						rs.getString(3), UuidBytes.from(rs.getBytes(4)), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
						rs.getString(9)), args.toArray());
	}

	private static CurrentUser currentUser() {
		var auth = SecurityContextHolder.getContext().getAuthentication();
		return auth != null && auth.getPrincipal() instanceof CurrentUser u ? u : null;
	}
}
