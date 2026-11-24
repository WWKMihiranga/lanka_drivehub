package lk.drivehub.catalogue.internal;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.persistence.BaseEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A course a school sells (frontend type: Package). */
@Entity
@Table(name = "training_package")
class TrainingPackage extends BaseEntity {

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 3)
	private VehicleClass cls;

	@Column(nullable = false, length = 120)
	private String name;

	@Column(nullable = false, length = 6)
	private String transmission;

	@JdbcTypeCode(SqlTypes.SMALLINT)
	@Column(nullable = false)
	private int lessons;

	@JdbcTypeCode(SqlTypes.SMALLINT)
	@Column(name = "theory_hours", nullable = false)
	private int theoryHours;

	@JdbcTypeCode(SqlTypes.SMALLINT)
	@Column(name = "duration_weeks", nullable = false)
	private int durationWeeks;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal price;

	@Column(nullable = false)
	private boolean instalments;

	@Column(name = "trial_vehicle", nullable = false)
	private boolean trialVehicle;

	@Column(nullable = false)
	private boolean popular;

	@Column(nullable = false)
	private boolean visible;

	@JdbcTypeCode(SqlTypes.SMALLINT)
	@Column(nullable = false)
	private int sort;

	protected TrainingPackage() {
	}

	/** New packages are shown on the public profile at once, after the school's existing ones. */
	TrainingPackage(UUID schoolId, Details d, int sort) {
		this.schoolId = schoolId;
		this.visible = true;
		this.sort = sort;
		update(d);
	}

	/** Packages page "Add package" / "Edit". Existing enrolments keep the price they signed up for. */
	void update(Details d) {
		this.cls = d.cls();
		this.name = d.name();
		this.transmission = d.transmission();
		this.lessons = d.lessons();
		this.theoryHours = d.theoryHours();
		this.durationWeeks = d.durationWeeks();
		this.price = d.price();
		this.instalments = d.instalments();
		this.trialVehicle = d.trialVehicle();
		this.popular = d.popular();
	}

	int sort() {
		return sort;
	}

	lk.drivehub.catalogue.PackageView toView() {
		return new lk.drivehub.catalogue.PackageView(getId(), schoolId, cls, name, transmission, lessons, theoryHours, durationWeeks, price,
				instalments, trialVehicle, popular, visible);
	}

	void setVisible(boolean visible) {
		this.visible = visible;
	}

	UUID schoolId() {
		return schoolId;
	}

	VehicleClass cls() {
		return cls;
	}

	String name() {
		return name;
	}

	String transmission() {
		return transmission;
	}

	int lessons() {
		return lessons;
	}

	int theoryHours() {
		return theoryHours;
	}

	int durationWeeks() {
		return durationWeeks;
	}

	BigDecimal price() {
		return price;
	}

	boolean instalments() {
		return instalments;
	}

	boolean trialVehicle() {
		return trialVehicle;
	}

	boolean popular() {
		return popular;
	}

	/** Checked and normalised by {@link PackageService} before it reaches the entity. */
	record Details(VehicleClass cls, String name, String transmission, int lessons, int theoryHours, int durationWeeks, BigDecimal price,
			boolean instalments, boolean trialVehicle, boolean popular) {
	}
}
