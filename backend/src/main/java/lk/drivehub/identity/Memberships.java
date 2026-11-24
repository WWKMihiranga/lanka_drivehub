package lk.drivehub.identity;

import java.util.Optional;
import java.util.UUID;

/** Lets other modules grant roles to users (e.g. learners grants STUDENT when a profile is linked). */
public interface Memberships {

	/** Idempotent: does nothing if the user already has a STUDENT membership. */
	void grantStudent(UUID userId, UUID studentId);

	/** The user account for a phone number (E.164), creating it if needed. */
	UUID userForPhone(String phoneE164, String displayName);

	Optional<UUID> userIdForPhone(String phoneE164);

	/** The verified phone (E.164) of an account. */
	Optional<String> phoneOf(UUID userId);

	/**
	 * Account deletion: signs the user out everywhere (refresh tokens revoked; access tokens lapse
	 * within 15 minutes), removes their roles and personal details. The phone can register again.
	 */
	void closeAccount(UUID userId);

	/** Replaces a placeholder display name (the phone number) with a real one. */
	void nameIfUnnamed(UUID userId, String displayName);

	/**
	 * A student's guardian (parent) can sign in with their phone and follow the student's progress,
	 * read-only. One child per guardian account for now (the membership is unique per role).
	 */
	void grantGuardian(String phoneE164, String name, UUID studentId);

	void revokeGuardian(String phoneE164, UUID studentId);

	/** The app language the user chose (en, si, ta). */
	void setLocale(UUID userId, String locale);
}
