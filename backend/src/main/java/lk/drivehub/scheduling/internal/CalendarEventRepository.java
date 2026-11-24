package lk.drivehub.scheduling.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface CalendarEventRepository extends JpaRepository<CalendarEvent, UUID> {

	/** Events that would clash with [start, end) for this instructor, vehicle or student. */
	@Query("""
			select e from CalendarEvent e
			where e.status <> 'cancelled' and e.startAt < :until and e.endAt > :since
			  and (e.instructorId = :instructorId or e.vehicleId = :vehicleId or e.studentId = :studentId)""")
	List<CalendarEvent> overlapping(Instant since, Instant until, UUID instructorId, UUID vehicleId, UUID studentId);

	@Query("select e from CalendarEvent e where e.schoolId = :schoolId and e.startAt >= :from and e.startAt < :to order by e.startAt")
	List<CalendarEvent> ofSchool(UUID schoolId, Instant from, Instant to);

	@Query("""
			select distinct e from CalendarEvent e left join e.attendees a
			where (e.studentId = :studentId or (e.type = 'theory' and a = :studentId)) and e.startAt >= :from and e.startAt < :to
			order by e.startAt""")
	List<CalendarEvent> ofStudent(UUID studentId, Instant from, Instant to);

	@Query("select e from CalendarEvent e where e.instructorId = :instructorId and e.startAt >= :from and e.startAt < :to order by e.startAt")
	List<CalendarEvent> ofInstructor(UUID instructorId, Instant from, Instant to);

	List<CalendarEvent> findByEnrolmentIdInOrderByStartAtAsc(Collection<UUID> enrolmentIds);
}
