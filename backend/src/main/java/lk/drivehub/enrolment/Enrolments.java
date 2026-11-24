package lk.drivehub.enrolment;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface Enrolments {

	List<String> SKILL_KEYS = List.of("mirrors", "movingOff", "steering", "reverseParking", "lManoeuvre", "roadRules", "speed",
			"junctions");

	Optional<EnrolmentView> byId(UUID enrolmentId);

	List<EnrolmentView> byIds(Collection<UUID> ids);

	List<EnrolmentView> ofSchool(UUID schoolId);

	List<EnrolmentView> ofStudent(UUID studentId);

	List<EnrolmentView> ofInstructor(UUID instructorId);

	/** Instructor's ratings after a lesson (0-5 per skill); unknown keys are rejected. */
	void rateSkills(UUID enrolmentId, Map<String, Integer> skills);

	/** Admin overview: every enrolment, oldest first. */
	List<EnrolmentView> all();

	/**
	 * A DMT written test ({@code written}) or trial ({@code trial}) result. A pass moves the licence
	 * stage on (written: learner's permit issued; trial: licensed); a fail counts the attempt. Trial
	 * results also update the school's first-try pass rate. The caller has checked the school.
	 */
	EnrolmentView recordResult(UUID enrolmentId, String test, boolean passed, java.time.LocalDate on, UUID byUser);

	/** The school booked the DMT trial for this date. */
	void trialBooked(UUID enrolmentId, java.time.LocalDate on);
}
