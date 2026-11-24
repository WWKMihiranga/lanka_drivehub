package lk.drivehub.instructors;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.shared.domain.VehicleClass;

public interface InstructorDirectory {

	/** Active instructors of a school, for its public profile, in roster order. */
	List<PublicInstructor> publicProfilesOf(UUID schoolId);

	/** Active instructors of a school with licence details (the school's own portal). */
	List<InstructorView> ofSchool(UUID schoolId);

	Optional<InstructorView> byId(UUID instructorId);

	/**
	 * Who a new enrolment is assigned to: the first instructor (roster order) who teaches the class,
	 * preferring a female instructor when asked; any instructor of the school as a last resort.
	 */
	Optional<InstructorView> assign(UUID schoolId, VehicleClass cls, boolean preferFemale);

	/** The school's leave from {@code from} on (requests and decisions), soonest first. */
	List<LeaveView> leaveOf(UUID schoolId, java.time.LocalDate from);

	/** Locks the instructor row until the transaction ends (booking). */
	void lock(UUID instructorId);

	/**
	 * Why the instructor can't teach in {@code [start, end)}: {@code instructor_leave} (approved leave
	 * that day) or {@code instructor_unavailable} (outside their open weekly hours), or empty.
	 */
	Optional<String> unavailableReason(UUID instructorId, ZonedDateTime start, ZonedDateTime end);

	/**
	 * Takes the instructor off the roster: no new enrolments or lessons, gone from the public profile,
	 * and their sign-in for the school ends. The caller checks they have no lessons or students left.
	 */
	void deactivate(UUID schoolId, UUID instructorId);
}
