package lk.drivehub.fleet;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface Fleet {

	List<VehicleView> ofSchool(UUID schoolId);

	Optional<VehicleView> byId(UUID vehicleId);

	/** Locks the vehicle row until the transaction ends (booking). */
	void lock(UUID vehicleId);

	/** Takes the vehicle out of the fleet for good (status {@code retired}). The caller checks it has no upcoming lessons. */
	void retire(UUID schoolId, UUID vehicleId);
}
