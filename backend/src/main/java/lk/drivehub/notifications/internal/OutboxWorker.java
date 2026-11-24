package lk.drivehub.notifications.internal;

/**
 * Whatever takes queued rows out of {@code notification_outbox}, chosen by
 * {@code drivehub.notifications.delivery}:
 * <ul>
 * <li>{@code local} (default): {@link OutboxDispatcher} sends them itself through an {@link SmsGateway}.</li>
 * <li>{@code broker}: {@link OutboxRelay} publishes them to RabbitMQ for notification-service.</li>
 * </ul>
 * Exactly one is active. {@link OutboxNotifier} wakes it right after a transaction that queued a message commits.
 */
interface OutboxWorker {

	void wakeUp();
}
