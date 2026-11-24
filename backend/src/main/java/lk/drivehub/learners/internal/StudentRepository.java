package lk.drivehub.learners.internal;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface StudentRepository extends JpaRepository<Student, UUID> {

	Optional<Student> findByPhone(String phone);

	Optional<Student> findByNicHash(String nicHash);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from Student s where s.id = :id")
	Optional<Student> lockById(UUID id);
}
