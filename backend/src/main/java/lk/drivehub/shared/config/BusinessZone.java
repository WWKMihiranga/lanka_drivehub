package lk.drivehub.shared.config;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** The time zone the schools operate in (Asia/Colombo). Use it for any "today" or "this month" rule. */
public record BusinessZone(ZoneId id) {

	public LocalDate dateOf(Instant instant) {
		return LocalDate.ofInstant(instant, id);
	}
}
