package lk.drivehub.scheduling.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import lk.drivehub.scheduling.Calendar;
import lk.drivehub.scheduling.EventView;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class JpaCalendar implements Calendar {

	private final CalendarEventRepository events;

	JpaCalendar(CalendarEventRepository events) {
		this.events = events;
	}

	@Override
	public List<EventView> ofSchool(UUID schoolId, Instant from, Instant to) {
		return events.ofSchool(schoolId, from, to).stream().map(CalendarEvent::toView).toList();
	}

	@Override
	public List<EventView> ofStudent(UUID studentId, Instant from, Instant to) {
		return events.ofStudent(studentId, from, to).stream().map(CalendarEvent::toView).toList();
	}

	@Override
	public List<EventView> ofInstructor(UUID instructorId, Instant from, Instant to) {
		return events.ofInstructor(instructorId, from, to).stream().map(CalendarEvent::toView).toList();
	}

	@Override
	public List<EventView> ofEnrolments(Collection<UUID> enrolmentIds) {
		return enrolmentIds.isEmpty() ? List.of()
				: events.findByEnrolmentIdInOrderByStartAtAsc(enrolmentIds).stream().map(CalendarEvent::toView).toList();
	}
}
