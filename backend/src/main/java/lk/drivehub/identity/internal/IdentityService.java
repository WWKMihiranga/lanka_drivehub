package lk.drivehub.identity.internal;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lk.drivehub.identity.Memberships;
import lk.drivehub.identity.PhoneVerified;
import lk.drivehub.shared.error.UnauthorizedException;
import lk.drivehub.shared.security.Grant;
import lk.drivehub.shared.security.Role;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IdentityService implements Memberships {

	private final UserAccountRepository users;
	private final MembershipRepository memberships;
	private final OtpService otp;
	private final TokenService tokens;
	private final PasswordEncoder passwords;
	private final ApplicationEventPublisher events;
	private final Clock clock;
	private final RefreshTokenRepository refreshTokens;

	IdentityService(UserAccountRepository users, MembershipRepository memberships, OtpService otp, TokenService tokens,
			PasswordEncoder passwords, ApplicationEventPublisher events, Clock clock, RefreshTokenRepository refreshTokens) {
		this.refreshTokens = refreshTokens;
		this.users = users;
		this.memberships = memberships;
		this.otp = otp;
		this.tokens = tokens;
		this.passwords = passwords;
		this.events = events;
		this.clock = clock;
	}

	/** Verifies the code, finds or creates the account, lets other modules link records, issues tokens. */
	@Transactional(noRollbackFor = UnauthorizedException.class)
	TokenService.Issued signInWithOtp(String phone, String code, String device) {
		otp.verify(phone, code);
		UserAccount user = users.findByPhone(phone).orElseGet(() -> users.save(UserAccount.withPhone(phone, phone)));
		if (!user.isActive()) {
			throw new UnauthorizedException("account-disabled", "This account is disabled.");
		}
		events.publishEvent(new PhoneVerified(user.getId(), phone));
		user.signedIn(clock.instant());
		return tokens.issue(user, device);
	}

	@Transactional
	TokenService.Issued signInWithPassword(String email, String password, String device) {
		UserAccount user = users.findByEmailIgnoreCase(email)
			.filter(u -> u.passwordHash() != null && passwords.matches(password, u.passwordHash()))
			.filter(UserAccount::isActive)
			.orElseThrow(() -> new UnauthorizedException("bad-credentials", "Email or password is wrong."));
		user.signedIn(clock.instant());
		return tokens.issue(user, device);
	}

	@Transactional(noRollbackFor = UnauthorizedException.class)
	TokenService.Issued refresh(String refreshToken, String device) {
		var rotated = tokens.rotate(refreshToken);
		UserAccount user = user(rotated.userId());
		if (!user.isActive()) {
			throw new UnauthorizedException("account-disabled", "This account is disabled.");
		}
		return tokens.issue(user, rotated.familyId(), device);
	}

	@Transactional
	void signOut(String refreshToken) {
		tokens.revoke(refreshToken);
	}

	UserAccount user(UUID id) {
		return users.findById(id).orElseThrow(() -> new UnauthorizedException("session-expired", "Sign in again."));
	}

	List<Grant> grantsOf(UUID userId) {
		return memberships.findByUserIdOrderByCreatedAtAsc(userId).stream().map(MembershipRow::toGrant).toList();
	}

	@Override
	@Transactional
	public void grantStudent(UUID userId, UUID studentId) {
		if (!memberships.existsByUserIdAndRole(userId, Role.STUDENT)) {
			memberships.save(MembershipRow.student(userId, studentId, clock.instant()));
		}
	}

	@Override
	@Transactional
	public UUID userForPhone(String phoneE164, String displayName) {
		return users.findByPhone(phoneE164).orElseGet(() -> users.save(UserAccount.withPhone(phoneE164, displayName))).getId();
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<String> phoneOf(UUID userId) {
		return users.findById(userId).map(UserAccount::phone);
	}

	@Override
	@Transactional
	public void nameIfUnnamed(UUID userId, String displayName) {
		users.findById(userId).ifPresent(u -> u.nameIfUnnamed(displayName));
	}

	@Override
	@Transactional
	public void closeAccount(UUID userId) {
		users.findById(userId).ifPresent(u -> {
			refreshTokens.revokeAllOf(userId, clock.instant());
			memberships.deleteAllOf(userId);
			u.close();
		});
	}

	/**
	 * A school added, changed or removed someone (staff, instructor, an approved school's owner).
	 * Synchronous and in the caller's transaction, so a failure rolls the school's change back. Grants
	 * are read again on every token refresh, so a removed role ends within the access-token lifetime.
	 */
	@org.springframework.context.event.EventListener
	@Transactional
	public void on(lk.drivehub.shared.security.SchoolAccessChanged e) {
		if (e.granted()) {
			UUID user = userForPhone(e.phoneE164(), e.name());
			nameIfUnnamed(user, e.name());
			memberships.findByUserIdAndRoleAndSchoolId(user, e.role(), e.schoolId()).ifPresentOrElse(m -> m.linkInstructor(e.instructorId()),
					() -> memberships.save(MembershipRow.school(user, e.role(), e.schoolId(), e.instructorId(), clock.instant())));
		}
		else {
			users.findByPhone(e.phoneE164())
				.flatMap(u -> memberships.findByUserIdAndRoleAndSchoolId(u.getId(), e.role(), e.schoolId()))
				.ifPresent(memberships::delete);
		}
	}

	@Override
	@Transactional
	public void grantGuardian(String phoneE164, String name, UUID studentId) {
		UUID user = userForPhone(phoneE164, name);
		nameIfUnnamed(user, name);
		if (memberships.findFirstByUserIdAndRole(user, Role.GUARDIAN).isEmpty()) {
			memberships.save(MembershipRow.guardian(user, studentId, clock.instant()));
		}
	}

	@Override
	@Transactional
	public void revokeGuardian(String phoneE164, UUID studentId) {
		users.findByPhone(phoneE164).flatMap(u -> memberships.findFirstByUserIdAndRole(u.getId(), Role.GUARDIAN))
			.filter(m -> studentId.equals(m.studentId())).ifPresent(memberships::delete);
	}

	@Override
	@Transactional
	public void setLocale(UUID userId, String locale) {
		users.findById(userId).ifPresent(u -> u.setLocale(locale));
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<UUID> userIdForPhone(String phoneE164) {
		return users.findByPhone(phoneE164).map(UserAccount::getId);
	}
}
