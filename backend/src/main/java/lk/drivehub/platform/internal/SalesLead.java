package lk.drivehub.platform.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lk.drivehub.shared.persistence.BaseEntity;

/** A "Book a demo" request from the For Schools page. */
@Entity
@Table(name = "sales_lead")
class SalesLead extends BaseEntity {

	@Column(nullable = false, length = 120)
	private String name;

	@Column(nullable = false, length = 160)
	private String school;

	@Column(nullable = false, length = 16)
	private String phone;

	@Column(nullable = false, length = 80)
	private String town;

	@Column(nullable = false, length = 20)
	private String status = "new";

	@jakarta.persistence.Column(length = 500)
	private String note;

	/** Admin follow-up: new, contacted, converted (they registered) or closed. */
	void followUp(String status, String note) {
		this.status = status;
		this.note = note;
	}

	protected SalesLead() {
	}

	lk.drivehub.platform.LeadView toView() {
		return new lk.drivehub.platform.LeadView(getId(), name, school, phone, town, getCreatedAt(), status, note);
	}

	SalesLead(String name, String school, String phone, String town) {
		this.name = name;
		this.school = school;
		this.phone = phone;
		this.town = town;
	}
}
