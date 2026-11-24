package lk.drivehub.instructors.internal;

import java.util.List;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface InstructorRepository extends JpaRepository<Instructor, UUID> {

	List<Instructor> findBySchoolIdAndActiveTrueOrderByCreatedAtAscIdAsc(UUID schoolId);

	boolean existsByLicenceNoAndIdNot(String licenceNo, UUID id);

	boolean existsByLicenceNo(String licenceNo);

	boolean existsBySchoolIdAndPhoneAndActiveTrueAndIdNot(UUID schoolId, String phone, UUID id);

	boolean existsBySchoolIdAndPhoneAndActiveTrue(UUID schoolId, String phone);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from Instructor i where i.id = :id")
	java.util.Optional<Instructor> lockById(UUID id);
}
