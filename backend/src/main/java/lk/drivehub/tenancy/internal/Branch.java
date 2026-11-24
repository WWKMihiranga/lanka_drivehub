package lk.drivehub.tenancy.internal;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lk.drivehub.shared.persistence.BaseEntity;
import lk.drivehub.tenancy.BranchView;

@Entity
@Table(name = "branch")
class Branch extends BaseEntity {

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(nullable = false, length = 120)
	private String name;

	@Column(nullable = false, length = 200)
	private String address;

	@Column(nullable = false, length = 80)
	private String town;

	@Column(nullable = false, precision = 9, scale = 6)
	private BigDecimal lat;

	@Column(nullable = false, precision = 9, scale = 6)
	private BigDecimal lon;

	@Column(nullable = false, length = 120)
	private String hours;

	protected Branch() {
	}

	Branch(UUID schoolId, Details d) {
		this.schoolId = schoolId;
		update(d);
	}

	/** Settings page "Add branch" / "Edit". */
	void update(Details d) {
		this.name = d.name();
		this.address = d.address();
		this.town = d.town();
		this.hours = d.hours();
		this.lat = d.lat();
		this.lon = d.lon();
	}

	UUID schoolId() {
		return schoolId;
	}

	/** Checked by {@link SchoolOwnerService}. */
	record Details(String name, String address, String town, String hours, BigDecimal lat, BigDecimal lon) {
	}

	BranchView toView() {
		return new BranchView(getId(), schoolId, name, address, town, lat, lon, hours);
	}
}
