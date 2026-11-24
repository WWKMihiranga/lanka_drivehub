package lk.drivehub.instructors.internal;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.instructors.InstructorDirectory;
import lk.drivehub.instructors.InstructorView;
import lk.drivehub.instructors.PublicInstructor;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.error.NotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class JpaInstructorDirectory implements InstructorDirectory {

	static final String UNAVAILABLE = "instructor_unavailable";
	static final String ON_LEAVE = "instructor_leave";

	private final InstructorRepository instructors;
	private final AvailabilityRepository availability;
	private final LeaveRepository leave;

	private final org.springframework.context.ApplicationEventPublisher events;
	private final lk.drivehub.shared.audit.AuditTrail audit;

	JpaInstructorDirectory(InstructorRepository instructors, AvailabilityRepository availability, LeaveRepository leave,
			org.springframework.context.ApplicationEventPublisher events, lk.drivehub.shared.audit.AuditTrail audit) {
		this.events = events;
		this.audit = audit;
		this.instructors = instructors;
		this.availability = availability;
		this.leave = leave;
	}

	@Override
	public List<PublicInstructor> publicProfilesOf(UUID schoolId) {
		return roster(schoolId).stream().map(Instructor::toPublic).toList();
	}

	@Override
	public List<InstructorView> ofSchool(UUID schoolId) {
		return roster(schoolId).stream().map(Instructor::toView).toList();
	}

	@Override
	public Optional<InstructorView> byId(UUID instructorId) {
		return instructors.findById(instructorId).map(Instructor::toView);
	}

	@Override
	public Optional<InstructorView> assign(UUID schoolId, VehicleClass cls, boolean preferFemale) {
		List<Instructor> all = roster(schoolId);
		List<Instructor> teaching = all.stream().filter(i -> i.teaches(cls)).toList();
		if (preferFemale) {
			var female = teaching.stream().filter(Instructor::isFemale).findFirst();
			if (female.isPresent()) {
				return female.map(Instructor::toView);
			}
		}
		return teaching.stream().findFirst().or(() -> all.stream().findFirst()).map(Instructor::toView);
	}

	@Override
	public List<lk.drivehub.instructors.LeaveView> leaveOf(UUID schoolId, java.time.LocalDate from) {
		return leave.findBySchoolIdAndDateGreaterThanEqualOrderByDateAsc(schoolId, from).stream().map(Leave::toView).toList();
	}

	@Override
	@Transactional
	public void lock(UUID instructorId) {
		instructors.lockById(instructorId).orElseThrow(() -> new NotFoundException("instructor", instructorId));
	}

	@Override
	public Optional<String> unavailableReason(UUID instructorId, ZonedDateTime start, ZonedDateTime end) {
		if (instructors.findById(instructorId).filter(Instructor::active).isEmpty()) {
			return Optional.of(UNAVAILABLE); // no longer on the roster
		}
		var day = start.toLocalDate();
		var leaveDay = leave.findByInstructorIdAndDate(instructorId, day);
		if (leaveDay.isPresent() && "approved".equals(leaveDay.get().status())) {
			return Optional.of(ON_LEAVE);
		}
		if (!end.toLocalDate().equals(day) && !end.toLocalTime().equals(LocalTime.MIDNIGHT)) {
			return Optional.of(UNAVAILABLE); // lessons don't run past midnight
		}
		var windows = availability.findByInstructorIdAndWeekdayOrderByStartAsc(instructorId, day.getDayOfWeek().getValue());
		return covered(windows, start.toLocalTime(), end.toLocalDate().equals(day) ? end.toLocalTime() : LocalTime.MAX)
				? Optional.empty() : Optional.of(UNAVAILABLE);
	}

	/** True when one continuous run of (touching or overlapping) windows contains [from, to). */
	static boolean covered(List<AvailabilityWindow> windows, LocalTime from, LocalTime to) {
		LocalTime runStart = null;
		LocalTime runEnd = null;
		for (var w : windows.stream().sorted(Comparator.comparing(AvailabilityWindow::start)).toList()) {
			if (runEnd != null && !w.start().isAfter(runEnd)) {
				if (w.end().isAfter(runEnd)) {
					runEnd = w.end();
				}
			}
			else {
				if (runStart != null && !from.isBefore(runStart) && !to.isAfter(runEnd)) {
					return true;
				}
				runStart = w.start();
				runEnd = w.end();
			}
		}
		return runStart != null && !from.isBefore(runStart) && !to.isAfter(runEnd);
	}

	@Override
	@Transactional
	public void deactivate(UUID schoolId, UUID instructorId) {
		Instructor i = instructors.findById(instructorId).filter(x -> x.schoolId().equals(schoolId) && x.active())
			.orElseThrow(() -> new NotFoundException("instructor", instructorId));
		i.deactivate();
		if (i.phone() != null) {
			events.publishEvent(lk.drivehub.shared.security.SchoolAccessChanged.revoke(schoolId, lk.drivehub.shared.security.Role.INSTRUCTOR, i.phone()));
		}
		audit.record("instructor.deactivate", "instructor", instructorId, schoolId, java.util.Map.of("name", i.name()));
	}

	private List<Instructor> roster(UUID schoolId) {
		return instructors.findBySchoolIdAndActiveTrueOrderByCreatedAtAscIdAsc(schoolId);
	}
}
