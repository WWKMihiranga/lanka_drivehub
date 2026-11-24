package lk.drivehub.notifications;

import java.time.Instant;

/** SMS volumes for the admin overview. */
public interface SmsUsage {

	/** Messages delivered (or queued for delivery) in {@code [from, to)}, all schools, all kinds. */
	long sentBetween(Instant from, Instant to);
}
