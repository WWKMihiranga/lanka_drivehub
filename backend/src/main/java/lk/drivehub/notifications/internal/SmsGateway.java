package lk.drivehub.notifications.internal;

/**
 * Delivers one rendered SMS. Throw to have the dispatcher retry later. Implementations: {@code log}
 * (now); a provider adapter (e.g. Notify.lk, Dialog) once a contract exists, selected with
 * {@code drivehub.sms.gateway}.
 */
interface SmsGateway {

	void deliver(String phoneE164, String text) throws Exception;
}
