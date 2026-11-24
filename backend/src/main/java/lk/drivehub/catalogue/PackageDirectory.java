package lk.drivehub.catalogue;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PackageDirectory {

	Optional<PackageView> byId(UUID packageId);

	/** All of the schools' packages, hidden ones included, in display order. */
	List<PackageView> ofSchools(Collection<UUID> schoolIds);
}
