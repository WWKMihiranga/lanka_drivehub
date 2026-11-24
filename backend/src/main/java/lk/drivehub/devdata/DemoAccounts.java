package lk.drivehub.devdata;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lk.drivehub.shared.persistence.UuidBytes;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Sign-in accounts for the demo story. Phones sign in with the local fixed code (246810); the
 * admin signs in with email and password. Local profile only.
 */
@Component
@ConditionalOnProperty(name = "drivehub.seed.enabled", havingValue = "true")
class DemoAccounts {

	/** {@code role} uses the frontend's role keys (ROLE_META in Controls.tsx). */
	record Account(String role, String name, String phone, String email, String password) {
	}

	static final String OWNER_PHONE = "+94771000001";
	static final String INSTRUCTOR_PHONE = "+94771000002";
	static final String FRONT_DESK_PHONE = "+94771000003";
	static final String ADMIN_EMAIL = "admin@drivehub.lk";
	static final String ADMIN_PASSWORD = "drivehub-admin";

	private final JdbcTemplate jdbc;
	private final PasswordEncoder passwords;
	private final Clock clock;

	DemoAccounts(JdbcTemplate jdbc, PasswordEncoder passwords, Clock clock) {
		this.jdbc = jdbc;
		this.passwords = passwords;
		this.clock = clock;
	}

	/** The accounts as shown on the local login page. */
	List<Account> list() {
		String dilini = jdbc.queryForObject("SELECT phone FROM student WHERE id = ?", String.class, UuidBytes.of(DemoIds.of("stu-01")));
		return List.of(new Account("student", "Dilini Fernando", dilini, null, null),
				new Account("owner", "Pradeep Rodrigo", OWNER_PHONE, null, null),
				new Account("instructor", "Chandani Perera", INSTRUCTOR_PHONE, null, null),
				new Account("admin", "Nadia (DriveHub)", null, ADMIN_EMAIL, ADMIN_PASSWORD));
	}

	void seed(DemoGenerator.Result people) {
		Instant now = clock.instant();
		UUID school = DemoIds.of("sch-01");

		// Dilini (student): her account owns her learner profile.
		var dilini = people.students().get(0);
		UUID diliniUser = user(DemoSeeder.e164(dilini.phone()), null, null, dilini.name(), now);
		jdbc.update("UPDATE student SET user_id = ? WHERE id = ?", UuidBytes.of(diliniUser), UuidBytes.of(DemoIds.of(dilini.id())));
		membership(diliniUser, "STUDENT", null, DemoIds.of(dilini.id()), null, now);

		// Lanka Drive Academy staff (school settings page roster).
		UUID owner = user(OWNER_PHONE, null, null, "Pradeep Rodrigo", now);
		membership(owner, "SCHOOL_OWNER", school, null, null, now);
		staff(school, owner, "Pradeep Rodrigo", OWNER_PHONE, "owner", now);

		UUID desk = user(FRONT_DESK_PHONE, null, null, "Nirosha Silva", now);
		membership(desk, "FRONT_DESK", school, null, null, now);
		staff(school, desk, "Nirosha Silva", FRONT_DESK_PHONE, "front_desk", now);

		UUID chandani = user(INSTRUCTOR_PHONE, null, null, "Chandani Perera", now);
		UUID ins02 = DemoIds.of("ins-02");
		jdbc.update("UPDATE instructor SET user_id = ?, phone = ? WHERE id = ?", UuidBytes.of(chandani), INSTRUCTOR_PHONE, UuidBytes.of(ins02));
		membership(chandani, "INSTRUCTOR", school, null, ins02, now);
		staff(school, chandani, "Chandani Perera", INSTRUCTOR_PHONE, "instructor", now);
		staff(school, null, "Sunil Wickramaratne", null, "instructor", now);
		staff(school, null, "Kamal Dias", null, "accountant", now);

		// The pending application's owner (no account until approved): told by SMS when it is decided.
		staff(DemoIds.of("sch-08"), null, "Hasitha Bandara", "+94771000008", "owner", now);

		// Platform admin.
		UUID admin = user(null, ADMIN_EMAIL, passwords.encode(ADMIN_PASSWORD), "Nadia (DriveHub)", now);
		membership(admin, "PLATFORM_ADMIN", null, null, null, now);
	}

	private UUID user(String phone, String email, String passwordHash, String name, Instant now) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO user_account (id, phone, email, password_hash, display_name, locale, status, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, 'en', 'active', ?, ?)""", UuidBytes.of(id), phone, email, passwordHash, name, Timestamp.from(now),
				Timestamp.from(now));
		return id;
	}

	private void membership(UUID user, String role, UUID school, UUID student, UUID instructor, Instant now) {
		jdbc.update("""
				INSERT INTO membership (id, user_id, role, school_id, student_id, instructor_id, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)""", UuidBytes.of(UUID.randomUUID()), UuidBytes.of(user), role, UuidBytes.of(school),
				UuidBytes.of(student), UuidBytes.of(instructor), Timestamp.from(now));
	}

	private void staff(UUID school, UUID user, String name, String phone, String role, Instant now) {
		jdbc.update("""
				INSERT INTO staff_member (id, school_id, user_id, display_name, phone, role, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", UuidBytes.of(UUID.randomUUID()), UuidBytes.of(school), UuidBytes.of(user), name, phone, role,
				Timestamp.from(now), Timestamp.from(now));
	}
}
