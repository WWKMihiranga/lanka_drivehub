package lk.drivehub.identity.internal;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lk.drivehub.shared.security.Grant;
import lk.drivehub.shared.security.Role;

import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "membership")
class MembershipRow {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(columnDefinition = "BINARY(16)")
	private UUID id;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Role role;

	@Column(name = "school_id")
	private UUID schoolId;

	@Column(name = "student_id")
	private UUID studentId;

	@Column(name = "instructor_id")
	private UUID instructorId;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected MembershipRow() {
	}

	static MembershipRow student(UUID userId, UUID studentId, Instant now) {
		var m = new MembershipRow();
		m.userId = userId;
		m.role = Role.STUDENT;
		m.studentId = studentId;
		m.createdAt = now;
		return m;
	}

	static MembershipRow admin(UUID userId, Instant now) {
		var m = new MembershipRow();
		m.userId = userId;
		m.role = Role.PLATFORM_ADMIN;
		m.createdAt = now;
		return m;
	}

	UUID userId() {
		return userId;
	}

	static MembershipRow guardian(UUID userId, UUID studentId, Instant now) {
		var m = new MembershipRow();
		m.userId = userId;
		m.role = Role.GUARDIAN;
		m.studentId = studentId;
		m.createdAt = now;
		return m;
	}

	UUID studentId() {
		return studentId;
	}

	static MembershipRow school(UUID userId, Role role, UUID schoolId, UUID instructorId, Instant now) {
		var m = new MembershipRow();
		m.userId = userId;
		m.role = role;
		m.schoolId = schoolId;
		m.instructorId = instructorId;
		m.createdAt = now;
		return m;
	}

	void linkInstructor(UUID instructorId) {
		this.instructorId = instructorId;
	}

	Grant toGrant() {
		return new Grant(role, schoolId, studentId, instructorId);
	}

	Role role() {
		return role;
	}
}
