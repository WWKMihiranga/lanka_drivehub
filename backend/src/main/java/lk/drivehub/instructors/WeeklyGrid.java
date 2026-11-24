package lk.drivehub.instructors;

import java.time.LocalTime;
import java.util.List;

/**
 * The availability grid the instructor app shows: Monday to Saturday by four day parts.
 * {@code open[day][slot]}, day 0 = Monday, slot order {@link #SLOTS}.
 * Day parts touch each other (lunch hour belongs to the morning) so an 11.30 lesson fits when both
 * morning and afternoon are open.
 */
public record WeeklyGrid(boolean[][] open) {

	public record Slot(String key, LocalTime start, LocalTime end) {
	}

	public static final List<Slot> SLOTS = List.of(
			new Slot("early", LocalTime.of(6, 0), LocalTime.of(9, 0)),
			new Slot("morning", LocalTime.of(9, 0), LocalTime.of(13, 0)),
			new Slot("afternoon", LocalTime.of(13, 0), LocalTime.of(16, 0)),
			new Slot("evening", LocalTime.of(16, 0), LocalTime.of(19, 0)));

	public static final int DAYS = 6;
}
