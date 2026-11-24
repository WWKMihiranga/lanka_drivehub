package lk.drivehub.scheduling;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Field names match the frontend's CalEvent type. */
public record EventView(UUID id, UUID schoolId, String type, String title, Instant start, Instant end, String status, UUID studentId,
		UUID enrolmentId, UUID instructorId, UUID vehicleId, UUID branchId, String pickup, Integer capacity, List<UUID> attendees,
		List<String> focus, String note) {
}
