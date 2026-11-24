package lk.drivehub.shared.jobs;

import java.util.OptionalInt;

/**
 * Which reminder step a date has reached: for steps {30, 14, 3} and 10 days left, the 14-day step.
 * A job that missed a day still sends the right step once (dedupe on the step), and a date found
 * late (e.g. a new enrolment with 10 days left) gets the step it is in, not every earlier one.
 */
public final class Thresholds {

	private Thresholds() {
	}

	/** The smallest step that is {@code >= daysLeft}; empty when beyond the largest step or already past (< 0). */
	public static OptionalInt step(long daysLeft, int... steps) {
		if (daysLeft < 0) {
			return OptionalInt.empty();
		}
		int best = Integer.MAX_VALUE;
		for (int s : steps) {
			if (s >= daysLeft && s < best) {
				best = s;
			}
		}
		return best == Integer.MAX_VALUE ? OptionalInt.empty() : OptionalInt.of(best);
	}
}
