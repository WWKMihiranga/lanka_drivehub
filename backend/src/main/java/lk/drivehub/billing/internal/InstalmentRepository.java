package lk.drivehub.billing.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface InstalmentRepository extends JpaRepository<Instalment, UUID> {

	List<Instalment> findByEnrolmentIdOrderByDueDateAscCreatedAtAsc(UUID enrolmentId);

	List<Instalment> findBySchoolIdAndStatus(UUID schoolId, String status);

	/** Serialises payments on one enrolment so two can't spend the same balance. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from Instalment i where i.enrolmentId = :enrolmentId")
	List<Instalment> lockByEnrolment(UUID enrolmentId);

	List<Instalment> findByEnrolmentIdInAndStatus(Collection<UUID> enrolmentIds, String status);
}
