package lk.drivehub.tenancy;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.Set;

/** Per-school booking and payment rules (replaces the UI's hard-coded 12 h, 30 %, 25k/30k/40k). */
public record SchoolSettingsView(int cancelCutoffHours, int depositPercent, BigDecimal depositRoundTo, BigDecimal bookingBalanceLimit,
		int lessonMinutes, Set<DayOfWeek> closedDays, int maxInstalments) {
}
