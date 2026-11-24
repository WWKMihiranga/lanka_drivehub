package lk.drivehub.catalogue.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.catalogue.PackageDirectory;
import lk.drivehub.catalogue.PackageView;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class JpaPackageDirectory implements PackageDirectory {

	private final TrainingPackageRepository packages;

	JpaPackageDirectory(TrainingPackageRepository packages) {
		this.packages = packages;
	}

	@Override
	public Optional<PackageView> byId(UUID packageId) {
		return packages.findById(packageId).map(TrainingPackage::toView);
	}

	@Override
	public List<PackageView> ofSchools(Collection<UUID> schoolIds) {
		return schoolIds.isEmpty() ? List.of() : packages.findBySchoolIdInOrderBySortAscIdAsc(schoolIds).stream().map(TrainingPackage::toView).toList();
	}
}
