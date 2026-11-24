package lk.drivehub.shared.security;

import java.util.UUID;

/**
 * A school gave or took away someone's sign-in for a role (staff added or removed, an instructor's
 * phone changed, a school approved). Published inside the change's transaction; the identity module
 * creates the account for the phone if needed and adds or removes the membership, so the person
 * signs in with the usual SMS code. Lives in {@code shared} so tenancy and instructors can publish it
 * without depending on identity (which would make a module cycle).
 *
 * @param phoneE164 mobile in E.164; the event is only published when there is one
 * @param instructorId set for {@link Role#INSTRUCTOR}, else null
 */
public record SchoolAccessChanged(UUID schoolId, Role role, String phoneE164, String name, UUID instructorId, boolean granted) {

	public static SchoolAccessChanged grant(UUID schoolId, Role role, String phoneE164, String name, UUID instructorId) {
		return new SchoolAccessChanged(schoolId, role, phoneE164, name, instructorId, true);
	}

	public static SchoolAccessChanged revoke(UUID schoolId, Role role, String phoneE164) {
		return new SchoolAccessChanged(schoolId, role, phoneE164, null, null, false);
	}
}
