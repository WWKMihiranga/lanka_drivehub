package lk.drivehub.instructors.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AvailabilityRepository extends JpaRepository<AvailabilityWindow, UUID> {

	List<AvailabilityWindow> findByInstructorIdOrderByWeekdayAscStartAsc(UUID instructorId);

	List<AvailabilityWindow> findByInstructorIdAndWeekdayOrderByStartAsc(UUID instructorId, int weekday);

	@Modifying
	@Query("delete from AvailabilityWindow w where w.instructorId = :instructorId and w.weekday between 1 and 6")
	void deleteWeekdays(UUID instructorId);
}
