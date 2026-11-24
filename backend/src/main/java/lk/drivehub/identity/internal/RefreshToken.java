package lk.drivehub.identity.internal;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.UuidGenerator;

/** Opaque, rotating refresh token. Only its SHA-256 is stored. */
@Entity
@Table(name = "refresh_token")
class RefreshToken {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(columnDefinition = "BINARY(16)")
	private UUID id;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@Column(name = "token_hash", nullable = false, length = 64)
	private String tokenHash;

	@Column(name = "family_id", nullable = false)
	private UUID familyId;

	@Column(length = 120)
	private String device;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected RefreshToken() {
	}

	RefreshToken(UUID userId, String tokenHash, UUID familyId, String device, Instant now, Instant expiresAt) {
		this.userId = userId;
		this.tokenHash = tokenHash;
		this.familyId = familyId;
		this.device = device;
		this.createdAt = now;
		this.expiresAt = expiresAt;
	}

	boolean active(Instant now) {
		return revokedAt == null && now.isBefore(expiresAt);
	}

	boolean revoked() {
		return revokedAt != null;
	}

	void revoke(Instant now) {
		if (revokedAt == null) {
			revokedAt = now;
		}
	}

	UUID userId() {
		return userId;
	}

	UUID familyId() {
		return familyId;
	}
}
