package lk.drivehub.shared.jobs;

import java.time.Instant;

/**
 * A background job (reminders, alerts, clean-ups). Each pass must be idempotent: jobs find work by
 * looking at the data "as of now" and use dedupe keys, so running a pass twice, late, or on two
 * instances at once sends nothing twice. {@link JobRunner} adds a cluster-wide lock on top.
 */
public interface ScheduledJob {

	/** Stable id, e.g. {@code lesson-reminders}; also the name of its lock. */
	String name();

	/** One pass as of {@code now}. Returns how many items it acted on (for logs and tests). */
	int run(Instant now);
}
