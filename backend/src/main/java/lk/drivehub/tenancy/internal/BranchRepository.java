package lk.drivehub.tenancy.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface BranchRepository extends JpaRepository<Branch, UUID> {

	/** Display order: the main branch was created first. */
	List<Branch> findBySchoolIdInOrderByCreatedAtAscIdAsc(Collection<UUID> schoolIds);
}
