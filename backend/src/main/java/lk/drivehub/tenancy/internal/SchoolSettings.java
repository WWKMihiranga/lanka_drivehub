package lk.drivehub.tenancy.internal;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lk.drivehub.tenancy.SchoolSettingsView;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "school_settings")
class SchoolSettings {

	@Id
	@Column(name = "school_id")
	private UUID schoolId;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(name = "cancel_cutoff_hours", nullable = false)
	private int cancelCutoffHours;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(name = "deposit_percent", nullable = false)
	private int depositPercent;

	@Column(name = "deposit_round_to", nullable = false, precision = 12, scale = 2)
	private BigDecimal depositRoundTo;

	@Column(name = "booking_balance_limit", nullable = false, precision = 12, scale = 2)
	private BigDecimal bookingBalanceLimit;

	@JdbcTypeCode(SqlTypes.SMALLINT)
	@Column(name = "lesson_minutes", nullable = false)
	private int lessonMinutes;

	@Column(name = "closed_weekdays", nullable = false, length = 20)
	private String closedWeekdays;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(name = "max_instalments", nullable = false)
	private int maxInstalments;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	@Column(nullable = false)
	private long version;

	protected SchoolSettings() {
	}

	void update(int cutoffHours, int depositPercent, BigDecimal balanceLimit, Instant now) {
		this.cancelCutoffHours = cutoffHours;
		this.depositPercent = depositPercent;
		this.bookingBalanceLimit = balanceLimit;
		this.updatedAt = now;
	}

	SchoolSettingsView toView() {
		var closed = closedWeekdays.isBlank() ? java.util.Set.<DayOfWeek>of()
				: Arrays.stream(closedWeekdays.split(",")).map(String::strip).map(Integer::parseInt).map(DayOfWeek::of)
					.collect(Collectors.toUnmodifiableSet());
		return new SchoolSettingsView(cancelCutoffHours, depositPercent, depositRoundTo, bookingBalanceLimit, lessonMinutes, closed,
				maxInstalments);
	}
}
