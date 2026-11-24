package lk.drivehub.instructors.internal;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lk.drivehub.shared.persistence.BaseEntity;

/** A day off. Only {@code approved} leave blocks bookings; the school approves requests. */
@Entity
@Table(name = "instructor_leave")
class Leave extends BaseEntity {

	@Column(name = "instructor_id", nullable = false)
	private UUID instructorId;

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(name = "leave_date", nullable = false)
	private LocalDate date;

	@Column(nullable = false, length = 20)
	private String status;

	@Column(length = 200)
	private String reason;

	@Column(name = "decided_by")
	private UUID decidedBy;

	@Column(name = "decided_at")
	private java.time.Instant decidedAt;

	protected Leave() {
	}

	Leave(UUID instructorId, UUID schoolId, LocalDate date, String reason) {
		this.instructorId = instructorId;
		this.schoolId = schoolId;
		this.date = date;
		this.reason = reason;
		this.status = "requested";
	}

	void decide(boolean approve, UUID by, java.time.Instant at) {
		status = approve ? "approved" : "rejected";
		decidedBy = by;
		decidedAt = at;
	}

	UUID schoolId() {
		return schoolId;
	}

	lk.drivehub.instructors.LeaveView toView() {
		return new lk.drivehub.instructors.LeaveView(getId(), instructorId, date, status, reason);
	}

	LocalDate date() {
		return date;
	}

	String status() {
		return status;
	}
}
