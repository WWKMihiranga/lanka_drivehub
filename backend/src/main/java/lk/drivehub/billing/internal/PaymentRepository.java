package lk.drivehub.billing.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface PaymentRepository extends JpaRepository<Payment, UUID> {

	boolean existsBySchoolIdAndRef(UUID schoolId, String ref);

	List<Payment> findBySchoolIdAndStatusIn(UUID schoolId, Collection<String> statuses);

	List<Payment> findByEnrolmentIdInAndStatusIn(Collection<UUID> enrolmentIds, Collection<String> statuses);
}
