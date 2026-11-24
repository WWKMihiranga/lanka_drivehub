package lk.drivehub.platform;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Read access to subscription plans for other modules. */
public interface PlanDirectory {

	/** Plan id to plan code ({@code starter}, {@code growth}, {@code multi}). */
	Map<UUID, String> codesById();

	Optional<PlanView> byId(UUID planId);

	/** Cheapest first. */
	List<PlanView> all();
}
