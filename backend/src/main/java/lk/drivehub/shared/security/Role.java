package lk.drivehub.shared.security;

import java.util.Set;

/** What a membership lets a user act as. Stored in {@code membership.role}. */
public enum Role {
	STUDENT, GUARDIAN, SCHOOL_OWNER, FRONT_DESK, ACCOUNTANT, INSTRUCTOR, PLATFORM_ADMIN;

	/** Roles that work inside one school (membership has a school_id). */
	public static final Set<Role> SCHOOL_STAFF = Set.of(SCHOOL_OWNER, FRONT_DESK, ACCOUNTANT, INSTRUCTOR);

	/** Staff who run the front office (calendar, enrolments, payments). */
	public static final Set<Role> OFFICE = Set.of(SCHOOL_OWNER, FRONT_DESK, ACCOUNTANT);
}
