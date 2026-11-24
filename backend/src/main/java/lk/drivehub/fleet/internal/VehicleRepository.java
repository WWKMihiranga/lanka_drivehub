package lk.drivehub.fleet.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

	List<Vehicle> findBySchoolIdOrderByCreatedAtAscIdAsc(UUID schoolId);

	boolean existsBySchoolIdAndReg(UUID schoolId, String reg);

	boolean existsBySchoolIdAndRegAndIdNot(UUID schoolId, String reg, UUID id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select v from Vehicle v where v.id = :id")
	Optional<Vehicle> lockById(UUID id);
}
