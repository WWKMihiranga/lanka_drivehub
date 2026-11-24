package lk.drivehub.notifications;

/**
 * Queues messages in {@code notification_outbox} inside the caller's transaction (so a rolled-back
 * booking sends nothing); the dispatcher sends them right after commit, with retries.
 */
public interface Notifier {

	enum Outcome {
		/** Will be sent. */
		QUEUED,
		/** Same dedupe key queued before: nothing new. */
		DUPLICATE,
		/** Recorded but not sent: the person turned SMS reminders off. */
		OPTED_OUT,
		/** Recorded but not sent: the school used its plan's SMS for this month. */
		OVER_ALLOWANCE
	}

	Outcome sms(Sms message);
}
