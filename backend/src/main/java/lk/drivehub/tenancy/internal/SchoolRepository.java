package lk.drivehub.tenancy.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface SchoolRepository extends JpaRepository<School, UUID> {

	List<School> findByStatusOrderByCreatedAtAscIdAsc(String status);

	Optional<School> findBySlugAndStatus(String slug, String status);

	List<School> findAllByOrderByCreatedAtAscIdAsc();

	boolean existsBySlug(String slug);

	boolean existsByDmtReg(String dmtReg);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from School s where s.id = :id")
	Optional<School> lockById(UUID id);
}
