package lk.drivehub.identity.internal;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lk.drivehub.shared.persistence.BaseEntity;

@Entity
@Table(name = "user_account")
class UserAccount extends BaseEntity {

	@Column(length = 16)
	private String phone;

	@Column(length = 254)
	private String email;

	@Column(name = "password_hash", length = 100)
	private String passwordHash;

	@Column(name = "totp_secret", columnDefinition = "VARBINARY(64)")
	private byte[] totpSecret;

	@Column(name = "display_name", nullable = false, length = 120)
	private String displayName;

	@Column(nullable = false, length = 2)
	private String locale = "si";

	@Column(nullable = false, length = 20)
	private String status = "active";

	@Column(name = "last_login_at")
	private Instant lastLoginAt;

	protected UserAccount() {
	}

	/** A platform admin: signs in with email and password. */
	static UserAccount admin(String email, String passwordHash, String displayName) {
		var u = new UserAccount();
		u.email = email;
		u.passwordHash = passwordHash;
		u.displayName = displayName;
		u.locale = "en";
		return u;
	}

	void setPasswordHash(String hash) {
		this.passwordHash = hash;
	}

	Instant lastLoginAt() {
		return lastLoginAt;
	}

	static UserAccount withPhone(String phone, String displayName) {
		var u = new UserAccount();
		u.phone = phone;
		u.displayName = displayName;
		return u;
	}

	void setLocale(String locale) {
		if (java.util.Set.of("en", "si", "ta").contains(locale)) {
			this.locale = locale;
		}
	}

	void nameIfUnnamed(String name) {
		if (name != null && !name.isBlank() && (displayName == null || displayName.equals(phone))) {
			displayName = name.strip();
		}
	}

	/** Account deletion: no way to sign in, no personal details left. The phone can sign up again. */
	void close() {
		phone = null;
		email = "deleted-" + getId() + "@deleted.invalid";
		passwordHash = null;
		totpSecret = null;
		displayName = "Deleted user";
		status = "disabled";
	}

	boolean isActive() {
		return "active".equals(status);
	}

	void signedIn(Instant at) {
		this.lastLoginAt = at;
	}

	String phone() {
		return phone;
	}

	String email() {
		return email;
	}

	String passwordHash() {
		return passwordHash;
	}

	String displayName() {
		return displayName;
	}

	String locale() {
		return locale;
	}
}
