package lk.drivehub.scheduling.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

/**
 * SRS 4.3 booking rules for one proposed lesson. A port of the frontend's {@code checkSlot}
 * (src/lib/rules.ts): same problem codes in the same order, so the UI's messages keep working,
 * plus {@code instructor_unavailable} / {@code instructor_leave} (approved: weekly hours and leave
 * are enforced). Pure function: callers load the data and hold the locks.
 */
final class SlotRules {

	record Lesson(Instant start, Instant end, LocalDate day) {
	}

	record Learner(UUID studentId, LocalDate permitDate, BigDecimal balance) {
	}

	record Course(VehicleClass cls, String transmission) {
	}

	record Teacher(UUID id, LocalDate licenceExpiry) {
	}

	record Car(UUID id, VehicleClass cls, String transmission, String status, LocalDate revenueExpiry, LocalDate insuranceExpiry) {
	}

	record Busy(UUID eventId, String status, Instant start, Instant end, UUID instructorId, UUID vehicleId, UUID studentId) {
	}

	private SlotRules() {
	}

	static List<String> check(Lesson lesson, Learner learner, Course course, Teacher teacher, Car car, List<Busy> events, Instant now,
			BigDecimal balanceLimit, UUID ignoreEventId, Optional<String> unavailable) {
		List<String> p = new ArrayList<>();
		if (lesson.start().isBefore(now)) {
			p.add("past");
		}
		if (learner.permitDate() == null) {
			p.add("no_permit");
		}
		if (!"active".equals(car.status())) { // maintenance, or retired from the fleet
			p.add("maintenance");
		}
		if (car.cls() != course.cls() || !car.transmission().equals(course.transmission())) {
			p.add("vehicle_class");
		}
		// A document is valid through its expiry date.
		if (expired(car.revenueExpiry(), lesson.day()) || expired(car.insuranceExpiry(), lesson.day())) {
			p.add("vehicle_docs");
		}
		if (expired(teacher.licenceExpiry(), lesson.day())) {
			p.add("instructor_docs");
		}
		if (learner.balance().compareTo(balanceLimit) > 0) {
			p.add("balance");
		}
		for (Busy ev : events) {
			if (ev.eventId().equals(ignoreEventId) || "cancelled".equals(ev.status())) {
				continue;
			}
			if (!(lesson.start().isBefore(ev.end()) && ev.start().isBefore(lesson.end()))) {
				continue;
			}
			if (teacher.id().equals(ev.instructorId())) {
				p.add("instructor_busy");
			}
			if (car.id().equals(ev.vehicleId())) {
				p.add("vehicle_busy");
			}
			if (learner.studentId().equals(ev.studentId())) {
				p.add("student_busy");
			}
		}
		unavailable.ifPresent(p::add);
		return List.copyOf(new LinkedHashSet<>(p));
	}

	private static boolean expired(LocalDate expiry, LocalDate day) {
		return expiry == null || expiry.isBefore(day);
	}
}
