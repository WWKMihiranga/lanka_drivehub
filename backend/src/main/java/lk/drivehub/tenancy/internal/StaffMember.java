package lk.drivehub.tenancy.internal;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lk.drivehub.shared.persistence.BaseEntity;
import lk.drivehub.tenancy.StaffView;

@Entity
@Table(name = "staff_member")
class StaffMember extends BaseEntity {

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "display_name", nullable = false, length = 120)
	private String displayName;

	@Column(length = 16)
	private String phone;

	@Column(nullable = false, length = 20)
	private String role;

	@Column(nullable = false)
	private boolean active;

	protected StaffMember() {
	}

	StaffMember(UUID schoolId, String displayName, String phoneE164, String role) {
		this.schoolId = schoolId;
		this.displayName = displayName;
		this.phone = phoneE164;
		this.role = role;
		this.active = true;
	}

	void update(String displayName, String role) {
		this.displayName = displayName;
		this.role = role;
	}

	void deactivate() {
		this.active = false;
	}

	UUID schoolId() {
		return schoolId;
	}

	String phone() {
		return phone;
	}

	String displayName() {
		return displayName;
	}

	boolean active() {
		return active;
	}

	String role() {
		return role;
	}

	StaffView toView() {
		return new StaffView(getId(), displayName, role, lk.drivehub.shared.domain.PhoneNumbers.display(phone), userId != null || phone != null);
	}
}
