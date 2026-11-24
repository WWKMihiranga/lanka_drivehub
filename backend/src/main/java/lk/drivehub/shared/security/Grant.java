package lk.drivehub.shared.security;

import java.util.UUID;

/** One membership, as carried in the access token. Unused ids are null. */
public record Grant(Role role, UUID schoolId, UUID studentId, UUID instructorId) {
}
