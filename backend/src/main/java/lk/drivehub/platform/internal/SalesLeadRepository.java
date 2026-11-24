package lk.drivehub.platform.internal;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface SalesLeadRepository extends JpaRepository<SalesLead, UUID> {

	java.util.List<SalesLead> findAllByOrderByCreatedAtDesc();
}
