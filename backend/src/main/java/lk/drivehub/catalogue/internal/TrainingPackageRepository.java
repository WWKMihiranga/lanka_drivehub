package lk.drivehub.catalogue.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface TrainingPackageRepository extends JpaRepository<TrainingPackage, UUID> {

	List<TrainingPackage> findBySchoolIdInAndVisibleTrueOrderBySortAscIdAsc(Collection<UUID> schoolIds);

	List<TrainingPackage> findBySchoolIdInOrderBySortAscIdAsc(Collection<UUID> schoolIds);
}
