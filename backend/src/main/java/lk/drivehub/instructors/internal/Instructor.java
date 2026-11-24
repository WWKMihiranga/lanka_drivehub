package lk.drivehub.instructors.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import lk.drivehub.instructors.PublicInstructor;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.persistence.BaseEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "instructor")
class Instructor extends BaseEntity {

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(name = "branch_id", nullable = false)
	private UUID branchId;

	@Column(name = "user_id")
	private UUID userId;

	@Column(nullable = false, length = 120)
	private String name;

	@Column(nullable = false, length = 6)
	private String gender;

	@Column(length = 16)
	private String phone;

	@Column(name = "licence_no", nullable = false, length = 30)
	private String licenceNo;

	@Column(name = "licence_expiry", nullable = false)
	private LocalDate licenceExpiry;

	@Column(nullable = false, precision = 2, scale = 1)
	private BigDecimal rating;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(nullable = false)
	private int years;

	@Column(nullable = false)
	private boolean active;

	@ElementCollection
	@CollectionTable(name = "instructor_language", joinColumns = @JoinColumn(name = "instructor_id"))
	@OrderColumn(name = "sort")
	@Column(name = "locale", length = 2)
	private List<String> languages = new ArrayList<>();

	@ElementCollection
	@CollectionTable(name = "instructor_class", joinColumns = @JoinColumn(name = "instructor_id"))
	@OrderColumn(name = "sort")
	@Column(name = "cls", length = 3)
	@Enumerated(EnumType.STRING)
	private List<VehicleClass> classes = new ArrayList<>();

	protected Instructor() {
	}

	/** New instructors start with no rating; it builds up from students' reviews. */
	Instructor(UUID schoolId, Details d) {
		this.schoolId = schoolId;
		this.rating = java.math.BigDecimal.ZERO;
		this.active = true;
		update(d);
	}

	/** Instructors page "Add instructor" / "Edit". */
	void update(Details d) {
		this.branchId = d.branchId();
		this.name = d.name();
		this.gender = d.gender();
		this.phone = d.phoneE164();
		this.licenceNo = d.licenceNo();
		this.licenceExpiry = d.licenceExpiry();
		this.years = d.years();
		// New instances: rows are rewritten rather than renumbered in place (see School#updateProfile).
		this.languages = new ArrayList<>(d.languages());
		this.classes = new ArrayList<>(d.classes());
	}

	void deactivate() {
		this.active = false;
	}

	boolean active() {
		return active;
	}

	String phone() {
		return phone;
	}

	String name() {
		return name;
	}

	/** Checked and normalised by {@link InstructorAdminService}. */
	record Details(UUID branchId, String name, String gender, String phoneE164, String licenceNo, LocalDate licenceExpiry, int years,
			List<String> languages, List<VehicleClass> classes) {
	}

	lk.drivehub.instructors.InstructorView toView() {
		return new lk.drivehub.instructors.InstructorView(getId(), schoolId, branchId, name, gender, List.copyOf(languages),
				List.copyOf(classes), licenceNo, licenceExpiry, rating, years, phone, active);
	}

	UUID schoolId() {
		return schoolId;
	}

	boolean teaches(VehicleClass cls) {
		return classes.contains(cls);
	}

	boolean isFemale() {
		return "female".equals(gender);
	}

	PublicInstructor toPublic() {
		return new PublicInstructor(getId(), schoolId, branchId, name, gender, List.copyOf(languages), List.copyOf(classes), rating,
				years);
	}
}
