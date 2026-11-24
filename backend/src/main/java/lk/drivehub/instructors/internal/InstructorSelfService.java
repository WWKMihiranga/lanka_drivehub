package lk.drivehub.instructors.internal;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import lk.drivehub.instructors.WeeklyGrid;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.error.BusinessRuleException;
import lk.drivehub.shared.error.ConflictException;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The instructor app's Availability page: weekly hours and leave requests. */
@Service
class InstructorSelfService {

	private final InstructorRepository instructors;
	private final AvailabilityRepository availability;
	private final LeaveRepository leave;
	private final BusinessZone zone;
	private final Clock clock;

	InstructorSelfService(InstructorRepository instructors, AvailabilityRepository availability, LeaveRepository leave, BusinessZone zone,
			Clock clock) {
		this.instructors = instructors;
		this.availability = availability;
		this.leave = leave;
		this.zone = zone;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	WeeklyGrid grid(CurrentUser user) {
		UUID id = user.requireInstructor().instructorId();
		boolean[][] open = new boolean[WeeklyGrid.DAYS][WeeklyGrid.SLOTS.size()];
		var windows = availability.findByInstructorIdOrderByWeekdayAscStartAsc(id);
		for (int d = 0; d < WeeklyGrid.DAYS; d++) {
			int weekday = d + 1;
			var ofDay = windows.stream().filter(w -> w.weekday() == weekday).toList();
			for (int s = 0; s < WeeklyGrid.SLOTS.size(); s++) {
				var slot = WeeklyGrid.SLOTS.get(s);
				open[d][s] = JpaInstructorDirectory.covered(ofDay, slot.start(), slot.end());
			}
		}
		return new WeeklyGrid(open);
	}

	/** Replaces Monday-Saturday hours with the open cells of the grid. */
	@Transactional
	WeeklyGrid saveGrid(CurrentUser user, WeeklyGrid grid) {
		UUID id = user.requireInstructor().instructorId();
		if (grid.open() == null || grid.open().length != WeeklyGrid.DAYS) {
			throw new InvalidParameterException("open", "Send 6 days (Monday to Saturday).");
		}
		availability.deleteWeekdays(id);
		availability.flush();
		for (int d = 0; d < WeeklyGrid.DAYS; d++) {
			boolean[] row = grid.open()[d];
			if (row == null || row.length != WeeklyGrid.SLOTS.size()) {
				throw new InvalidParameterException("open", "Each day needs " + WeeklyGrid.SLOTS.size() + " day parts.");
			}
			for (int s = 0; s < row.length; s++) {
				if (row[s]) {
					var slot = WeeklyGrid.SLOTS.get(s);
					availability.save(new AvailabilityWindow(id, d + 1, slot.start(), slot.end()));
				}
			}
		}
		return grid(user);
	}

	@Transactional
	UUID requestLeave(CurrentUser user, LocalDate date, String reason) {
		var grant = user.requireInstructor();
		if (date.isBefore(zone.dateOf(clock.instant()))) {
			throw new BusinessRuleException("leave-in-past", "Pick today or a later day.");
		}
		if (leave.findByInstructorIdAndDate(grant.instructorId(), date).isPresent()) {
			throw new ConflictException("leave-exists", "You've already asked for that day.");
		}
		instructors.findById(grant.instructorId()).orElseThrow(() -> new NotFoundException("instructor", grant.instructorId()));
		return leave.save(new Leave(grant.instructorId(), grant.schoolId(), date, reason)).getId();
	}
}
