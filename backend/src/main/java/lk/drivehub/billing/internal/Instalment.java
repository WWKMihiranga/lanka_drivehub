package lk.drivehub.billing.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lk.drivehub.shared.persistence.BaseEntity;

@Entity
@Table(name = "instalment")
class Instalment extends BaseEntity {

	@Column(name = "enrolment_id", nullable = false)
	private UUID enrolmentId;

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(name = "student_id", nullable = false)
	private UUID studentId;

	@Column(nullable = false, length = 60)
	private String label;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal amount;

	@Column(name = "due_date", nullable = false)
	private LocalDate dueDate;

	@Column(nullable = false, length = 12)
	private String status;

	protected Instalment() {
	}

	Instalment(UUID enrolmentId, UUID schoolId, UUID studentId, String label, BigDecimal amount, LocalDate dueDate) {
		this.enrolmentId = enrolmentId;
		this.schoolId = schoolId;
		this.studentId = studentId;
		this.label = label;
		this.amount = amount;
		this.dueDate = dueDate;
		this.status = "due";
	}

	void markPaid() {
		status = "paid";
	}

	/** No longer owed (package changed, enrolment cancelled). */
	void cancel() {
		status = "cancelled";
	}

	/** Partly paid when the plan changed: what was paid stays as a paid instalment of that amount. */
	void closeAt(BigDecimal paidSoFar) {
		amount = paidSoFar;
		status = "paid";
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

	String label() {
		return label;
	}

	BigDecimal amount() {
		return amount;
	}

	LocalDate dueDate() {
		return dueDate;
	}

	String status() {
		return status;
	}
}
