package lk.drivehub.instructors.internal;

import java.time.LocalTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** One open block of weekly hours, in business time (Asia/Colombo). */
@Entity
@Table(name = "instructor_availability")
class AvailabilityWindow {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(columnDefinition = "BINARY(16)")
	private UUID id;

	@Column(name = "instructor_id", nullable = false)
	private UUID instructorId;

	/** ISO: 1 = Monday ... 7 = Sunday. */
	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(nullable = false)
	private int weekday;

	@Column(name = "start_time", nullable = false)
	private LocalTime start;

	@Column(name = "end_time", nullable = false)
	private LocalTime end;

	protected AvailabilityWindow() {
	}

	AvailabilityWindow(UUID instructorId, int weekday, LocalTime start, LocalTime end) {
		this.instructorId = instructorId;
		this.weekday = weekday;
		this.start = start;
		this.end = end;
	}

	int weekday() {
		return weekday;
	}

	LocalTime start() {
		return start;
	}

	LocalTime end() {
		return end;
	}
}
