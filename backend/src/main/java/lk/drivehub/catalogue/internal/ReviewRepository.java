package lk.drivehub.catalogue.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ReviewRepository extends JpaRepository<Review, UUID> {

	List<Review> findByEnrolmentIdIn(Collection<UUID> enrolmentIds);

	boolean existsByEnrolmentId(UUID enrolmentId);

	@Query("select r from Review r where r.schoolId = :schoolId and r.status = 'published' order by r.createdAt desc, r.id")
	List<Review> publishedFor(UUID schoolId);

	@Query("select r from Review r where r.schoolId in :schoolIds and r.status = 'published' order by r.createdAt desc, r.id")
	List<Review> latestPublished(Collection<UUID> schoolIds, Limit limit);
}
