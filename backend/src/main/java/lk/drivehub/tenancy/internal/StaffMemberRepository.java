package lk.drivehub.tenancy.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface StaffMemberRepository extends JpaRepository<StaffMember, UUID> {

	List<StaffMember> findBySchoolIdAndActiveTrueOrderByCreatedAtAscIdAsc(UUID schoolId);

	boolean existsBySchoolIdAndPhoneAndActiveTrue(UUID schoolId, String phone);
}
