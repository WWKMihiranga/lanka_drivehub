package lk.drivehub.scheduling.internal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import lk.drivehub.scheduling.EventView;
import lk.drivehub.shared.persistence.BaseEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "calendar_event")
class CalendarEvent extends BaseEntity {

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(nullable = false, length = 12)
	private String type;

	@Column(nullable = false, length = 160)
	private String title;

	@Column(name = "start_at", nullable = false)
	private Instant startAt;

	@Column(name = "end_at", nullable = false)
	private Instant endAt;

	@Column(nullable = false, length = 12)
	private String status;

	@Column(name = "student_id")
	private UUID studentId;

	@Column(name = "enrolment_id")
	private UUID enrolmentId;

	@Column(name = "instructor_id")
	private UUID instructorId;

	@Column(name = "vehicle_id")
	private UUID vehicleId;

	@Column(name = "branch_id")
	private UUID branchId;

	@Column(length = 160)
	private String pickup;

	@JdbcTypeCode(SqlTypes.SMALLINT)
	private Integer capacity;

	@Column(length = 500)
	private String note;

	@Column(name = "booked_by")
	private UUID bookedBy;

	@Column(name = "cancelled_at")
	private Instant cancelledAt;

	@ElementCollection
	@CollectionTable(name = "event_attendee", joinColumns = @JoinColumn(name = "event_id"))
	@Column(name = "student_id")
	private Set<UUID> attendees = new LinkedHashSet<>();

	@ElementCollection
	@CollectionTable(name = "event_focus", joinColumns = @JoinColumn(name = "event_id"))
	@OrderColumn(name = "sort")
	@Column(name = "skill_key", length = 20)
	private List<String> focus = new ArrayList<>();

	protected CalendarEvent() {
	}

	static CalendarEvent lesson(UUID schoolId, String title, Instant start, Instant end, UUID studentId, UUID enrolmentId,
			UUID instructorId, UUID vehicleId, UUID branchId, String pickup, UUID bookedBy) {
		var e = new CalendarEvent();
		e.schoolId = schoolId;
		e.type = "lesson";
		e.title = title;
		e.startAt = start;
		e.endAt = end;
		e.status = "scheduled";
		e.studentId = studentId;
		e.enrolmentId = enrolmentId;
		e.instructorId = instructorId;
		e.vehicleId = vehicleId;
		e.branchId = branchId;
		e.pickup = pickup;
		e.bookedBy = bookedBy;
		return e;
	}

	/** A theory class, DMT written test or trial, or NTMI medical booked by the office. */
	static CalendarEvent appointment(UUID schoolId, String type, String title, Instant start, Instant end, UUID studentId, UUID enrolmentId,
			UUID instructorId, UUID vehicleId, UUID branchId, Integer capacity, java.util.Collection<UUID> attendees, String note, UUID bookedBy) {
		var e = new CalendarEvent();
		e.schoolId = schoolId;
		e.type = type;
		e.title = title;
		e.startAt = start;
		e.endAt = end;
		e.status = "scheduled";
		e.studentId = studentId;
		e.enrolmentId = enrolmentId;
		e.instructorId = instructorId;
		e.vehicleId = vehicleId;
		e.branchId = branchId;
		e.capacity = capacity;
		e.attendees.addAll(attendees);
		e.note = note;
		e.bookedBy = bookedBy;
		return e;
	}

	/** Reschedule: same length, new start. */
	void move(Instant start, Instant end) {
		this.startAt = start;
		this.endAt = end;
	}

	void cancel(Instant now) {
		status = "cancelled";
		cancelledAt = now;
	}

	void setStatus(String status) {
		this.status = status;
	}

	UUID schoolId() {
		return schoolId;
	}

	String type() {
		return type;
	}

	String status() {
		return status;
	}

	Instant start() {
		return startAt;
	}

	Instant end() {
		return endAt;
	}

	UUID studentId() {
		return studentId;
	}

	UUID enrolmentId() {
		return enrolmentId;
	}

	UUID instructorId() {
		return instructorId;
	}

	UUID vehicleId() {
		return vehicleId;
	}

	EventView toView() {
		return new EventView(getId(), schoolId, type, title, startAt, endAt, status, studentId, enrolmentId, instructorId, vehicleId, branchId,
				pickup, capacity, attendees.isEmpty() && !"theory".equals(type) ? null : List.copyOf(attendees),
				focus.isEmpty() ? null : List.copyOf(focus), note);
	}
}
