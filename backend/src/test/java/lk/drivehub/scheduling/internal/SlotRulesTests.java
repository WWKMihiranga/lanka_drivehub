package lk.drivehub.scheduling.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

import org.junit.jupiter.api.Test;

/** Port of the checkSlot cases in the frontend's src/lib/rules.test.ts, plus the hours rules. */
class SlotRulesTests {

	static final ZoneId Z = ZoneId.of("Asia/Colombo");
	static final Instant NOW = LocalDate.of(2026, 11, 16).atTime(9, 0).atZone(Z).toInstant();
	static final UUID INS = UUID.randomUUID(), VEH = UUID.randomUUID(), STU = UUID.randomUUID(), OTHER = UUID.randomUUID();

	static SlotRules.Lesson lesson(LocalDate d, int h) {
		Instant s = d.atTime(h, 0).atZone(Z).toInstant();
		return new SlotRules.Lesson(s, s.plusSeconds(3600), d);
	}

	static final SlotRules.Learner LEARNER = new SlotRules.Learner(STU, LocalDate.of(2026, 9, 1), BigDecimal.valueOf(10_000));
	static final SlotRules.Course CAR_AUTO = new SlotRules.Course(VehicleClass.B, "auto");
	static final SlotRules.Teacher TEACHER = new SlotRules.Teacher(INS, LocalDate.of(2027, 9, 15));
	static final SlotRules.Car VITZ = new SlotRules.Car(VEH, VehicleClass.B, "auto", "active", LocalDate.of(2027, 6, 30), LocalDate.of(2027, 5, 20));

	static List<String> check(SlotRules.Lesson l, SlotRules.Learner learner, SlotRules.Car car, List<SlotRules.Busy> busy, Optional<String> hours) {
		return SlotRules.check(l, learner, CAR_AUTO, TEACHER, car, busy, NOW, BigDecimal.valueOf(25_000), null, hours);
	}

	@Test
	void acceptsAFreeFutureSlot() {
		assertThat(check(lesson(LocalDate.of(2026, 11, 18), 10), LEARNER, VITZ, List.of(), Optional.empty())).isEmpty();
	}

	@Test
	void rejectsASlotThatClashesWithTheInstructor() {
		var l = lesson(LocalDate.of(2026, 11, 18), 10);
		var busy = new SlotRules.Busy(UUID.randomUUID(), "scheduled", l.start().plusSeconds(1800), l.end().plusSeconds(1800), INS, OTHER, OTHER);
		assertThat(check(l, LEARNER, VITZ, List.of(busy), Optional.empty())).containsExactly("instructor_busy");
	}

	@Test
	void ignoresCancelledEventsAndTouchingSlots() {
		var l = lesson(LocalDate.of(2026, 11, 18), 10);
		var cancelled = new SlotRules.Busy(UUID.randomUUID(), "cancelled", l.start(), l.end(), INS, VEH, STU);
		var before = new SlotRules.Busy(UUID.randomUUID(), "scheduled", l.start().minusSeconds(3600), l.start(), INS, VEH, STU);
		assertThat(check(l, LEARNER, VITZ, List.of(cancelled, before), Optional.empty())).isEmpty();
	}

	@Test
	void rejectsAPastSlotAndAWrongVehicleClass() {
		var bike = new SlotRules.Car(VEH, VehicleClass.A, "manual", "active", LocalDate.of(2027, 8, 31), LocalDate.of(2027, 8, 10));
		assertThat(check(lesson(LocalDate.of(2026, 11, 15), 10), LEARNER, bike, List.of(), Optional.empty()))
			.contains("past", "vehicle_class");
	}

	@Test
	void permitBalanceDocumentsMaintenanceAndHours() {
		var noPermit = new SlotRules.Learner(STU, null, BigDecimal.valueOf(30_000));
		var tired = new SlotRules.Car(VEH, VehicleClass.B, "auto", "maintenance", LocalDate.of(2026, 11, 17), LocalDate.of(2027, 1, 1));
		assertThat(check(lesson(LocalDate.of(2026, 11, 18), 10), noPermit, tired, List.of(), Optional.of("instructor_unavailable")))
			.containsExactly("no_permit", "maintenance", "vehicle_docs", "balance", "instructor_unavailable");
	}

	@Test
	void aDocumentIsValidOnItsExpiryDay() {
		var lastDay = new SlotRules.Car(VEH, VehicleClass.B, "auto", "active", LocalDate.of(2026, 11, 18), LocalDate.of(2026, 11, 18));
		assertThat(check(lesson(LocalDate.of(2026, 11, 18), 10), LEARNER, lastDay, List.of(), Optional.empty())).isEmpty();
	}
}
