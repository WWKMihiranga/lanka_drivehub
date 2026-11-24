package lk.drivehub.instructors;

import java.time.LocalDate;
import java.util.UUID;

/** Status: requested, approved, rejected, withdrawn. Only approved leave blocks bookings. */
public record LeaveView(UUID id, UUID instructorId, LocalDate date, String status, String reason) {
}
