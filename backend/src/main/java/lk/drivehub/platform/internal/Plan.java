package lk.drivehub.platform.internal;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lk.drivehub.shared.persistence.BaseEntity;

@Entity
@Table(name = "plan")
class Plan extends BaseEntity {

	@Column(nullable = false, length = 20)
	private String code;

	@Column(nullable = false, length = 60)
	private String name;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal price;

	@Column(name = "max_students")
	private Integer maxStudents;

	@Column(name = "sms_per_month", nullable = false)
	private int smsPerMonth;

	@Column(name = "max_branches")
	private Integer maxBranches;

	protected Plan() {
	}

	String code() {
		return code;
	}

	String name() {
		return name;
	}

	BigDecimal price() {
		return price;
	}

	/** Admin Plans page. {@code null} limits are unlimited. */
	void update(String name, BigDecimal price, Integer maxStudents, int smsPerMonth, Integer maxBranches) {
		this.name = name;
		this.price = price;
		this.maxStudents = maxStudents;
		this.smsPerMonth = smsPerMonth;
		this.maxBranches = maxBranches;
	}

	lk.drivehub.platform.PlanView toView() {
		return new lk.drivehub.platform.PlanView(getId(), code, name, price, maxStudents, smsPerMonth, maxBranches);
	}
}
