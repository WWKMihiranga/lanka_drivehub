package lk.drivehub.tenancy.internal;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface SchoolSettingsRepository extends JpaRepository<SchoolSettings, UUID> {
}
