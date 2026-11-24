package lk.drivehub.shared.security;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import lk.drivehub.shared.error.ForbiddenException;

/**
 * The signed-in caller, built from the access token. Services take it as a parameter and use the
 * {@code require*} methods, so every tenant check happens on the server from the token, never
 * from ids in the request body.
 */
public record CurrentUser(UUID userId, String name, List<Grant> grants) {

	public boolean has(Role role) {
		return grants.stream().anyMatch(g -> g.role() == role);
	}

	/** The caller's student profile; 403 if they have none. */
	public UUID requireStudent() {
		return grants.stream().filter(g -> g.role() == Role.STUDENT).map(Grant::studentId).findFirst()
			.orElseThrow(() -> forbidden("This needs a student account."));
	}

	/** Whose student app the caller may view: their own profile, else the child they are guardian of. */
	public UUID requireStudentOrGuardian() {
		return studentId().or(() -> grants.stream().filter(g -> g.role() == Role.GUARDIAN).map(Grant::studentId).findFirst())
			.orElseThrow(() -> forbidden("This needs a student or guardian account."));
	}

	public Optional<UUID> studentId() {
		return grants.stream().filter(g -> g.role() == Role.STUDENT).map(Grant::studentId).findFirst();
	}

	/** Asserts the caller works at {@code schoolId} in one of {@code roles}; 403 otherwise. */
	public void requireSchool(UUID schoolId, Set<Role> roles) {
		boolean ok = grants.stream().anyMatch(g -> schoolId.equals(g.schoolId()) && roles.contains(g.role()));
		if (!ok) {
			throw forbidden("You don't have access to this school.");
		}
	}

	/** The caller's instructor grant (first one if they teach at several schools); 403 if none. */
	public Grant requireInstructor() {
		return grants.stream().filter(g -> g.role() == Role.INSTRUCTOR).findFirst()
			.orElseThrow(() -> forbidden("This needs an instructor account."));
	}

	public void requireAdmin() {
		if (!has(Role.PLATFORM_ADMIN)) {
			throw forbidden("This needs a platform admin account.");
		}
	}

	private static ForbiddenException forbidden(String message) {
		return new ForbiddenException(message);
	}
}
