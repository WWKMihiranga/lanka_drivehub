package lk.drivehub.enrolment.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface EnrolmentRepository extends JpaRepository<Enrolment, UUID> {

	List<Enrolment> findBySchoolIdOrderByCreatedAtAsc(UUID schoolId);

	List<Enrolment> findByStudentIdOrderByCreatedAtAsc(UUID studentId);

	List<Enrolment> findByInstructorIdOrderByCreatedAtAsc(UUID instructorId);

	List<Enrolment> findAllByOrderByCreatedAtAsc();

	/** Novice intake: new enrolments (not cancelled) created in [from, to). */
	@Query("select count(e) from Enrolment e where e.schoolId = :schoolId and e.status <> 'cancelled' and e.createdAt >= :from and e.createdAt < :to")
	long intake(UUID schoolId, Instant from, Instant to);

	/** Students who sat the DMT trial at least once, and those who passed on the first try. */
	@Query("""
			select count(e), sum(case when e.stage = 'licensed' and e.trialAttempts = 1 then 1 else 0 end)
			from Enrolment e where e.schoolId = :schoolId and e.trialAttempts > 0""")
	List<Object[]> trialStats(UUID schoolId);
}
