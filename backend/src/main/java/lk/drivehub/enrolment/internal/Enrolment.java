package lk.drivehub.enrolment.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

import lk.drivehub.enrolment.EnrolmentView;
import lk.drivehub.enrolment.Enrolments;
import lk.drivehub.shared.domain.Money;
import lk.drivehub.shared.persistence.BaseEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "enrolment")
class Enrolment extends BaseEntity {

	@Column(name = "student_id", nullable = false)
	private UUID studentId;

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(name = "package_id", nullable = false)
	private UUID packageId;

	@Column(name = "instructor_id", nullable = false)
	private UUID instructorId;

	@Column(name = "branch_id", nullable = false)
	private UUID branchId;

	@Column(name = "instructor_preference", nullable = false, length = 6)
	private String instructorPreference;

	@Column(nullable = false, length = 20)
	private String status;

	@Column(nullable = false, length = 20)
	private String stage;

	@Column(nullable = false, length = 10)
	private String channel;

	@Column(name = "medical_date", nullable = false)
	private LocalDate medicalDate;

	@Column(name = "written_date")
	private LocalDate writtenDate;

	@Column(name = "written_result", length = 4)
	private String writtenResult;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(name = "written_attempts", nullable = false)
	private int writtenAttempts;

	@Column(name = "permit_date")
	private LocalDate permitDate;

	@Column(name = "trial_date")
	private LocalDate trialDate;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(name = "trial_attempts", nullable = false)
	private int trialAttempts;

	@Column(name = "licensed_date")
	private LocalDate licensedDate;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal total;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal paid;

	@JdbcTypeCode(SqlTypes.SMALLINT)
	@Column(name = "lessons_total", nullable = false)
	private int lessonsTotal;

	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	private String notes;

	@ElementCollection
	@CollectionTable(name = "enrolment_skill", joinColumns = @JoinColumn(name = "enrolment_id"))
	@MapKeyColumn(name = "skill_key", length = 20)
	@Column(name = "score", nullable = false)
	@JdbcTypeCode(SqlTypes.TINYINT)
	private Map<String, Integer> skills = new LinkedHashMap<>();

	protected Enrolment() {
	}

	Enrolment(UUID studentId, UUID schoolId, UUID packageId, UUID instructorId, UUID branchId, String preference, String status,
			String channel, LocalDate medicalDate, BigDecimal total, int lessonsTotal) {
		this.studentId = studentId;
		this.schoolId = schoolId;
		this.packageId = packageId;
		this.instructorId = instructorId;
		this.branchId = branchId;
		this.instructorPreference = preference;
		this.status = status;
		this.stage = "medical";
		this.channel = channel;
		this.medicalDate = medicalDate;
		this.total = total;
		this.paid = BigDecimal.ZERO;
		this.lessonsTotal = lessonsTotal;
		Enrolments.SKILL_KEYS.forEach(k -> skills.put(k, 0));
	}

	void addPaid(BigDecimal amount) {
		paid = paid.add(amount).min(total);
		if ("pending".equals(status)) {
			status = "active"; // the deposit is in
		}
	}

	/** A failed DMT written test: the attempt counts, the student stays at the written stage. */
	void failWritten(LocalDate on) {
		writtenDate = on;
		writtenResult = "fail";
		writtenAttempts++;
	}

	/** A failed DMT trial: the attempt counts, the student stays at the trial stage. */
	void failTrial(LocalDate on) {
		trialDate = on;
		trialAttempts++;
	}

	/** The DMT trial date the school booked (shown on the licence journey). */
	void bookTrial(LocalDate on) {
		trialDate = on;
	}

	int trialAttempts() {
		return trialAttempts;
	}

	/** A refund or reversed payment: the money is no longer counted as paid. */
	void subtractPaid(BigDecimal amount) {
		paid = paid.subtract(amount).max(BigDecimal.ZERO);
	}

	void assignInstructor(UUID instructorId, UUID branchId) {
		this.instructorId = instructorId;
		this.branchId = branchId;
	}

	/** Moves to another of the school's packages: its price becomes the total, its lessons the allowance. */
	void changePackage(UUID packageId, BigDecimal total, int lessonsTotal) {
		this.packageId = packageId;
		this.total = total;
		this.lessonsTotal = lessonsTotal;
	}

	void cancel(String reason) {
		this.status = "cancelled";
		if (reason != null && !reason.isBlank()) {
			this.notes = (notes == null || notes.isBlank() ? "" : notes + "\n") + "Cancelled: " + reason.strip();
		}
	}

	UUID studentId() {
		return studentId;
	}

	UUID packageId() {
		return packageId;
	}

	UUID instructorId() {
		return instructorId;
	}

	BigDecimal paid() {
		return paid;
	}

	void setSkills(Map<String, Integer> next) {
		skills.putAll(next);
	}

	/** Applies one step of the licence journey; returns what was recorded (for the audit row). */
	Map<String, Object> advance(String to, LocalDate today) {
		Map<String, Object> patch = new LinkedHashMap<>();
		switch (to) {
			case "written" -> {
				medicalDate = today;
				patch.put("medicalDate", today.toString());
			}
			case "permit" -> {
				writtenDate = today;
				writtenResult = "pass";
				writtenAttempts++;
				permitDate = today;
				patch.put("writtenDate", today.toString());
				patch.put("writtenResult", "pass");
				patch.put("permitDate", today.toString());
			}
			case "licensed" -> {
				licensedDate = today;
				trialDate = today;
				trialAttempts++;
				status = "completed";
				patch.put("licensedDate", today.toString());
			}
			default -> {
			}
		}
		stage = to;
		return patch;
	}

	UUID schoolId() {
		return schoolId;
	}

	String stage() {
		return stage;
	}

	String status() {
		return status;
	}

	EnrolmentView toView() {
		Map<String, Integer> s = new LinkedHashMap<>();
		Enrolments.SKILL_KEYS.forEach(k -> s.put(k, skills.getOrDefault(k, 0)));
		return new EnrolmentView(getId(), studentId, schoolId, packageId, instructorId, branchId, status, stage, getCreatedAt(), medicalDate,
				writtenDate, writtenResult, writtenAttempts, permitDate, trialDate, trialAttempts, licensedDate, Money.forJson(total),
				Money.forJson(paid), lessonsTotal, s, notes, instructorPreference);
	}
}
