package lk.drivehub.identity.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.error.ConflictException;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;
import lk.drivehub.shared.error.UnauthorizedException;
import lk.drivehub.shared.security.CurrentUser;
import lk.drivehub.shared.security.Role;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admin "Team" page: the platform admins, adding and removing one, and changing your own password. */
@Tag(name = "Admin")
@RestController
class AdminAccountsController {

	/** Admin passwords: at least 12 characters (they can change any school's status). */
	static final int MIN_PASSWORD = 12;

	private final UserAccountRepository users;
	private final MembershipRepository memberships;
	private final RefreshTokenRepository refreshTokens;
	private final PasswordEncoder passwords;
	private final AuditTrail audit;
	private final Clock clock;

	AdminAccountsController(UserAccountRepository users, MembershipRepository memberships, RefreshTokenRepository refreshTokens,
			PasswordEncoder passwords, AuditTrail audit, Clock clock) {
		this.users = users;
		this.memberships = memberships;
		this.refreshTokens = refreshTokens;
		this.passwords = passwords;
		this.audit = audit;
		this.clock = clock;
	}

	record AdminView(UUID id, String name, String email, Instant lastLoginAt, boolean you) {
	}

	@Operation(summary = "Platform admins")
	@GetMapping("/admin/admins")
	@Transactional(readOnly = true)
	List<AdminView> list(@AuthenticationPrincipal CurrentUser user) {
		user.requireAdmin();
		return memberships.findByRoleOrderByCreatedAtAsc(Role.PLATFORM_ADMIN).stream()
			.flatMap(m -> users.findById(m.userId()).stream())
			.map(u -> new AdminView(u.getId(), u.displayName(), u.email(), u.lastLoginAt(), u.getId().equals(user.userId())))
			.toList();
	}

	@Operation(summary = "Add a platform admin with a first password (they should change it)")
	@PostMapping("/admin/admins")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	AdminView add(@AuthenticationPrincipal CurrentUser user, @RequestBody NewAdmin b) {
		user.requireAdmin();
		String name = b.name() == null ? "" : b.name().strip();
		if (name.isEmpty() || name.length() > 120) {
			throw new InvalidParameterException("name", "Enter their name.");
		}
		String email = b.email() == null ? "" : b.email().strip().toLowerCase(Locale.ROOT);
		if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || email.length() > 254) {
			throw new InvalidParameterException("email", "Enter their work email.");
		}
		checkPassword("password", b.password());
		if (users.findByEmailIgnoreCase(email).isPresent()) {
			throw new ConflictException("email-in-use", email + " already has an account.");
		}
		UserAccount u = users.save(UserAccount.admin(email, passwords.encode(b.password()), name));
		memberships.save(MembershipRow.admin(u.getId(), clock.instant()));
		audit.record("admin.add", "user", u.getId(), null, Map.of("email", email));
		return new AdminView(u.getId(), name, email, null, false);
	}

	@Operation(summary = "Remove a platform admin (not yourself; one always remains)")
	@DeleteMapping("/admin/admins/{userId}")
	@Transactional
	ResponseEntity<Void> remove(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID userId) {
		user.requireAdmin();
		if (userId.equals(user.userId())) {
			throw new ConflictException("remove-self", "You can't remove yourself. Ask another admin.");
		}
		var admins = memberships.findByRoleOrderByCreatedAtAsc(Role.PLATFORM_ADMIN);
		MembershipRow m = admins.stream().filter(x -> x.userId().equals(userId)).findFirst()
			.orElseThrow(() -> new NotFoundException("admin", userId));
		memberships.delete(m);
		refreshTokens.revokeAllOf(userId, clock.instant());
		audit.record("admin.remove", "user", userId, null, Map.of());
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "Change my password (platform admins)")
	@PostMapping("/auth/password/change")
	@Transactional
	ResponseEntity<Void> changePassword(@AuthenticationPrincipal CurrentUser user, @RequestBody Change b) {
		user.requireAdmin();
		UserAccount u = users.findById(user.userId()).orElseThrow(() -> new UnauthorizedException("session-expired", "Sign in again."));
		if (b.current() == null || u.passwordHash() == null || !passwords.matches(b.current(), u.passwordHash())) {
			throw new InvalidParameterException("current", "Your current password is wrong.");
		}
		checkPassword("next", b.next());
		u.setPasswordHash(passwords.encode(b.next()));
		audit.record("admin.password", "user", u.getId(), null, Map.of());
		return ResponseEntity.noContent().build();
	}

	private static void checkPassword(String field, String password) {
		if (password == null || password.length() < MIN_PASSWORD || password.length() > 200) {
			throw new InvalidParameterException(field, "Use at least " + MIN_PASSWORD + " characters.");
		}
	}

	record NewAdmin(String name, String email, String password) {
	}

	record Change(String current, String next) {
	}
}
