package lk.drivehub.identity.internal;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "otp_challenge")
class OtpChallenge {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(columnDefinition = "BINARY(16)")
	private UUID id;

	@Column(nullable = false, length = 16)
	private String phone;

	@Column(nullable = false, length = 20)
	private String purpose;

	@Column(name = "code_hash", nullable = false, length = 100)
	private String codeHash;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(nullable = false)
	private int attempts;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "consumed_at")
	private Instant consumedAt;

	@Column(name = "requested_ip", length = 45)
	private String requestedIp;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected OtpChallenge() {
	}

	OtpChallenge(String phone, String purpose, String codeHash, Instant now, Instant expiresAt, String ip) {
		this.phone = phone;
		this.purpose = purpose;
		this.codeHash = codeHash;
		this.createdAt = now;
		this.expiresAt = expiresAt;
		this.requestedIp = ip;
	}

	boolean usable(Instant now, int maxAttempts) {
		return consumedAt == null && now.isBefore(expiresAt) && attempts < maxAttempts;
	}

	void failedAttempt() {
		attempts++;
	}

	void consume(Instant now) {
		consumedAt = now;
	}

	String codeHash() {
		return codeHash;
	}
}
