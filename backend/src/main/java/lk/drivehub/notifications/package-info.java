/**
 * Notifications: SMS (later WhatsApp/push) from si/ta/en templates, through an outbox.
 * <p>
 * Callers queue with {@link lk.drivehub.notifications.Notifier} inside their own transaction; the
 * dispatcher sends due rows after commit and retries failures with back-off. There is no SMS
 * provider yet: the {@code log} gateway (default) writes each message to the log, and the
 * local-only inbox page ({@code /api/v1/dev/inbox}) shows what would have reached each phone.
 * Public API: {@link lk.drivehub.notifications.Notifier}, {@link lk.drivehub.notifications.Sms},
 * {@link lk.drivehub.notifications.NotificationPrefs}, {@link lk.drivehub.notifications.SmsUsage}.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Notifications")
package lk.drivehub.notifications;
