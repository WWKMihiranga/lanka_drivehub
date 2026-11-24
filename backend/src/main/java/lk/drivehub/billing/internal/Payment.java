package lk.drivehub.billing.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lk.drivehub.shared.persistence.BaseEntity;

@Entity
@Table(name = "payment")
class Payment extends BaseEntity {

	@Column(name = "enrolment_id", nullable = false)
	private UUID enrolmentId;

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(name = "student_id", nullable = false)
	private UUID studentId;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal amount;

	@Column(nullable = false, length = 10)
	private String method;

	@Column(nullable = false, length = 10)
	private String status;

	@Column(nullable = false, length = 40)
	private String ref;

	@Column(name = "gateway_ref", length = 80)
	private String gatewayRef;

	@Column(nullable = false, length = 60)
	private String label;

	@Column(name = "recorded_by")
	private UUID recordedBy;

	@Column(name = "paid_at")
	private Instant paidAt;

	protected Payment() {
	}

	Payment(UUID enrolmentId, UUID schoolId, UUID studentId, BigDecimal amount, String method, String ref, String label) {
		this.enrolmentId = enrolmentId;
		this.schoolId = schoolId;
		this.studentId = studentId;
		this.amount = amount;
		this.method = method;
		this.ref = ref;
		this.label = label;
		this.status = "pending";
	}

	void paid(String method, String gatewayRef, Instant at, UUID recordedBy) {
		this.method = method;
		this.gatewayRef = gatewayRef;
		this.paidAt = at;
		this.recordedBy = recordedBy;
		this.status = "paid";
	}

	void refunded() {
		this.status = "refunded";
	}

	void failed() {
		this.status = "failed";
	}

	void relabel(String label) {
		this.label = label;
	}

	boolean pending() {
		return "pending".equals(status);
	}

	UUID enrolmentId() {
		return enrolmentId;
	}

	UUID schoolId() {
		return schoolId;
	}

	UUID studentId() {
		return studentId;
	}

	BigDecimal amount() {
		return amount;
	}

	String method() {
		return method;
	}

	String status() {
		return status;
	}

	String ref() {
		return ref;
	}

	String label() {
		return label;
	}

	Instant paidAt() {
		return paidAt;
	}
}
