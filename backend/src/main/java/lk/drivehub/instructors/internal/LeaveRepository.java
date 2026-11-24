package lk.drivehub.instructors.internal;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface LeaveRepository extends JpaRepository<Leave, UUID> {

	Optional<Leave> findByInstructorIdAndDate(UUID instructorId, LocalDate date);

	java.util.List<Leave> findBySchoolIdAndDateGreaterThanEqualOrderByDateAsc(UUID schoolId, LocalDate from);
}
