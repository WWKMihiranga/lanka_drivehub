package lk.drivehub.learners.internal;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lk.drivehub.learners.StudentRecord;
import lk.drivehub.shared.domain.PhoneNumbers;
import lk.drivehub.shared.persistence.BaseEntity;

@Entity
@Table(name = "student")
class Student extends BaseEntity {

	@Column(name = "user_id")
	private UUID userId;

	@Column(nullable = false, length = 120)
	private String name;

	@Column(name = "nic_encrypted", columnDefinition = "VARBINARY(128)")
	private byte[] nicEncrypted;

	@Column(name = "nic_hash", length = 64)
	private String nicHash;

	@Column(name = "nic_masked", length = 20)
	private String nicMasked;

	private LocalDate dob;

	@Column(nullable = false, length = 16)
	private String phone;

	@Column(length = 254)
	private String email;

	@Column(nullable = false, length = 2)
	private String language;

	@Column(length = 6)
	private String gender;

	@Column(nullable = false, length = 80)
	private String town;

	@jakarta.persistence.Column(name = "anonymised_at")
	private java.time.Instant anonymisedAt;

	protected Student() {
	}

	Student(String name, LocalDate dob, String phone, String email, String language, String gender, String town) {
		this.name = name;
		this.dob = dob;
		this.phone = phone;
		this.email = email;
		this.language = language;
		this.gender = gender;
		this.town = town == null ? "" : town;
	}

	/** Corrected details; each null argument stays as it is. */
	void update(String name, LocalDate dob, String phone, String language, String gender, String town) {
		if (name != null) {
			this.name = name;
		}
		if (dob != null) {
			this.dob = dob;
		}
		if (phone != null) {
			this.phone = phone;
		}
		if (language != null) {
			this.language = language;
		}
		if (gender != null) {
			this.gender = gender.isEmpty() ? null : gender;
		}
		if (town != null) {
			this.town = town;
		}
	}

	String phone() {
		return phone;
	}

	void setNic(byte[] encrypted, String hash, String masked) {
		this.nicEncrypted = encrypted;
		this.nicHash = hash;
		this.nicMasked = masked;
	}

	boolean hasNic() {
		return nicHash != null;
	}

	void linkUser(UUID userId) {
		if (this.userId == null) {
			this.userId = userId;
		}
	}

	UUID userId() {
		return userId;
	}

	String name() {
		return name;
	}

	String language() {
		return language;
	}

	byte[] nicEncrypted() {
		return nicEncrypted;
	}

	boolean anonymised() {
		return anonymisedAt != null;
	}

	/**
	 * Account deletion: erases everything that identifies the person. The row stays because
	 * enrolments and payments (kept by law) point at it. The phone becomes a unique placeholder
	 * so the real number can register again.
	 */
	void anonymise(java.time.Instant now) {
		name = "Deleted student";
		nicEncrypted = null;
		nicHash = null;
		nicMasked = null;
		dob = null;
		phone = "del-" + getId().toString().replace("-", "").substring(0, 12);
		email = null;
		gender = null;
		town = "";
		userId = null;
		anonymisedAt = now;
	}

	StudentRecord toRecord(Guardian g) {
		if (anonymisedAt != null) {
			return new StudentRecord(getId(), null, name, StudentRecord.WITHHELD, null, StudentRecord.WITHHELD, null, language, null, "", null);
		}
		return new StudentRecord(getId(), userId, name, nicMasked, dob, PhoneNumbers.display(phone), email, language, gender, town,
				g == null ? null : new StudentRecord.GuardianRecord(g.name(), PhoneNumbers.display(g.phone()), g.relation()));
	}
}
