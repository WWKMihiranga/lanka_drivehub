package lk.drivehub.learners.internal;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface GuardianRepository extends JpaRepository<Guardian, UUID> {
}
