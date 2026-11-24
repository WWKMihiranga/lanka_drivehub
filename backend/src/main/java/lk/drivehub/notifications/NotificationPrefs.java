package lk.drivehub.notifications;

import java.util.UUID;

/** A person's reminder choices (student profile page). Accounts without a saved choice get SMS reminders. */
public interface NotificationPrefs {

	record Prefs(boolean sms, boolean whatsapp) {
	}

	Prefs of(UUID userId);

	/** Removes everything stored for the account (account deletion). */
	void forget(UUID userId);
}
