package lk.drivehub.system;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lk.drivehub.shared.config.BusinessZone;

import org.springframework.boot.info.BuildProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/meta}: lets the frontend confirm it can reach the API and agree on "today". */
@Tag(name = "System")
@RestController
class MetaController {

	private final Clock clock;
	private final BusinessZone zone;
	private final String version;

	MetaController(Clock clock, BusinessZone zone, ObjectProvider<BuildProperties> build) {
		this.clock = clock;
		this.zone = zone;
		BuildProperties props = build.getIfAvailable();
		this.version = props != null ? props.getVersion() : "dev";
	}

	@Operation(summary = "API name, version and the server's notion of now and today")
	@GetMapping("/meta")
	Meta meta() {
		Instant now = clock.instant();
		return new Meta("drivehub-api", version, now, zone.id().getId(), zone.dateOf(now));
	}

	record Meta(String name, String version, Instant now, String zone, LocalDate today) {
	}
}
