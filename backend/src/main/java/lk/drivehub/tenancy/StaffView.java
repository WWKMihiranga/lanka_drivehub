package lk.drivehub.tenancy;

import java.util.UUID;

/** A school's staff roster entry. Roles: owner, front_desk, accountant, instructor. */
public record StaffView(UUID id, String name, String role, String phone, boolean hasAccount) {
}
