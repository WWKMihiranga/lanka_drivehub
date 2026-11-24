package lk.drivehub.identity.internal;

import java.util.List;
import java.util.UUID;

import lk.drivehub.shared.security.Role;

import org.springframework.data.jpa.repository.JpaRepository;

interface MembershipRepository extends JpaRepository<MembershipRow, UUID> {

	List<MembershipRow> findByUserIdOrderByCreatedAtAsc(UUID userId);

	List<MembershipRow> findByRoleOrderByCreatedAtAsc(Role role);

	boolean existsByUserIdAndRole(UUID userId, Role role);

	java.util.Optional<MembershipRow> findFirstByUserIdAndRole(UUID userId, Role role);

	java.util.Optional<MembershipRow> findByUserIdAndRoleAndSchoolId(UUID userId, Role role, UUID schoolId);

	@org.springframework.data.jpa.repository.Modifying
	@org.springframework.data.jpa.repository.Query("delete from MembershipRow m where m.userId = :user")
	int deleteAllOf(UUID user);
}
