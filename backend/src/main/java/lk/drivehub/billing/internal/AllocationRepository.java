package lk.drivehub.billing.internal;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

interface AllocationRepository extends JpaRepository<Allocation, Allocation.Key> {

	List<Allocation> findByKeyInstalmentIdIn(Collection<java.util.UUID> instalmentIds);
}
