package lk.drivehub.scheduling.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import lk.drivehub.enrolment.EnrolmentCancelled;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** A cancelled enrolment's upcoming lessons and appointments are cancelled with it (no SMS: the school tells the student). */
@Component
class EnrolmentCancellations {

	private final CalendarEventRepository events;
	private final Clock clock;

	EnrolmentCancellations(CalendarEventRepository events, Clock clock) {
		this.events = events;
		this.clock = clock;
	}

	@EventListener
	@Transactional
	void on(EnrolmentCancelled e) {
		Instant now = clock.instant();
		events.findByEnrolmentIdInOrderByStartAtAsc(List.of(e.enrolmentId())).stream()
			.filter(ev -> "scheduled".equals(ev.status()) && ev.start().isAfter(now))
			.forEach(ev -> ev.cancel(now));
	}
}
