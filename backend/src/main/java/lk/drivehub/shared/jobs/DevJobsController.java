package lk.drivehub.shared.jobs;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.shared.error.NotFoundException;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Local only ({@code drivehub.dev-tools=true}): run a job now instead of waiting for its schedule,
 * e.g. {@code curl -X POST localhost:8080/api/v1/dev/jobs/lesson-reminders}.
 */
@Tag(name = "Dev tools (local only)")
@RestController
@ConditionalOnProperty(name = "drivehub.dev-tools", havingValue = "true")
class DevJobsController {

	private final Map<String, ScheduledJob> jobs = new TreeMap<>();
	private final JobRunner runner;

	DevJobsController(List<ScheduledJob> jobs, JobRunner runner) {
		jobs.forEach(j -> this.jobs.put(j.name(), j));
		this.runner = runner;
	}

	@Operation(summary = "Background jobs that can be run now")
	@GetMapping("/dev/jobs")
	List<String> list() {
		return List.copyOf(jobs.keySet());
	}

	@Operation(summary = "Run one pass of a job now")
	@PostMapping("/dev/jobs/{name}")
	Map<String, Object> run(@PathVariable String name) {
		ScheduledJob job = jobs.get(name);
		if (job == null) {
			throw new NotFoundException("job", name);
		}
		int n = runner.run(job);
		return Map.of("job", name, "items", n);
	}
}
