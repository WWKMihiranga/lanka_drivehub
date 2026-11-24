package lk.drivehub.shared.jobs;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Runs a {@link ScheduledJob} while holding a MySQL named lock ({@code GET_LOCK}), so when several
 * API instances run, each pass happens on one of them only. A pass that can't get the lock is
 * skipped (another instance is doing it). Failures are logged, never thrown at the scheduler.
 */
@Component
public class JobRunner {

	private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

	/** Returned when another instance holds the job's lock. */
	public static final int SKIPPED = -1;

	private final JdbcTemplate jdbc;
	private final Clock clock;

	JobRunner(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	public int run(ScheduledJob job) {
		return run(job, clock.instant());
	}

	public int run(ScheduledJob job, Instant now) {
		Integer done = jdbc.execute((ConnectionCallback<Integer>) con -> {
			String lock = "drivehub:job:" + job.name();
			if (!acquire(con, lock)) {
				log.debug("Job {} skipped: running elsewhere", job.name());
				return SKIPPED;
			}
			try {
				int n = job.run(now);
				if (n > 0) {
					log.info("Job {}: {} item(s)", job.name(), n);
				}
				return n;
			}
			catch (RuntimeException e) {
				log.error("Job {} failed", job.name(), e);
				return 0;
			}
			finally {
				try (PreparedStatement ps = con.prepareStatement("SELECT RELEASE_LOCK(?)")) {
					ps.setString(1, lock);
					ps.execute();
				}
			}
		});
		return done == null ? 0 : done;
	}

	private static boolean acquire(Connection con, String lock) throws java.sql.SQLException {
		try (PreparedStatement ps = con.prepareStatement("SELECT GET_LOCK(?, 0)")) {
			ps.setString(1, lock);
			try (ResultSet rs = ps.executeQuery()) {
				return rs.next() && rs.getInt(1) == 1;
			}
		}
	}
}
