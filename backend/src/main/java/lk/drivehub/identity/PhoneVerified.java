package lk.drivehub.identity;

import java.util.UUID;

/**
 * Published (synchronously, inside the sign-in transaction) after a user proves they own a phone
 * number. Listeners may link records to the user (e.g. a walk-in student claiming their account)
 * and add memberships; the access token issued right after includes them.
 */
public record PhoneVerified(UUID userId, String phone) {
}
