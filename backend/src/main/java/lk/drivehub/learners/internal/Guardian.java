package lk.drivehub.learners.internal;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Parent or guardian of a student under 18 (one per student). */
@Entity
@Table(name = "guardian")
class Guardian {

	@Id
	@Column(name = "student_id")
	private UUID studentId;

	@Column(nullable = false, length = 120)
	private String name;

	@Column(nullable = false, length = 16)
	private String phone;

	@Column(nullable = false, length = 30)
	private String relation;

	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	@Column(nullable = false)
	private long version;

	protected Guardian() {
	}

	Guardian(UUID studentId, String name, String phone, String relation, Instant now) {
		this.studentId = studentId;
		this.name = name;
		this.phone = phone;
		this.relation = relation;
		this.createdAt = now;
		this.updatedAt = now;
	}

	void update(String name, String phone, String relation, Instant now) {
		this.name = name;
		this.phone = phone;
		this.relation = relation;
		this.updatedAt = now;
	}

	UUID studentId() {
		return studentId;
	}

	String name() {
		return name;
	}

	String phone() {
		return phone;
	}

	String relation() {
		return relation;
	}
}
