package lk.drivehub.scheduling;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read access to calendars for portal views. Windows are [from, to) on event start. */
public interface Calendar {

	List<EventView> ofSchool(UUID schoolId, Instant from, Instant to);

	/** The student's own events plus theory classes they're on the list for. */
	List<EventView> ofStudent(UUID studentId, Instant from, Instant to);

	List<EventView> ofInstructor(UUID instructorId, Instant from, Instant to);

	/** All events of these enrolments (student file, instructor's students). */
	List<EventView> ofEnrolments(java.util.Collection<UUID> enrolmentIds);
}
