package lk.drivehub.notifications.internal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import lk.drivehub.notifications.NotificationPrefs.Prefs;
import lk.drivehub.shared.audit.AuditTrail;
import lk.drivehub.shared.error.BusinessRuleException;
import lk.drivehub.shared.security.CurrentUser;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Profile page "SMS reminders" / "WhatsApp reminders" switches. */
@Tag(name = "Me")
@RestController
class NotificationPrefsController {

	private final JdbcNotificationPrefs prefs;
	private final AuditTrail audit;

	NotificationPrefsController(JdbcNotificationPrefs prefs, AuditTrail audit) {
		this.prefs = prefs;
		this.audit = audit;
	}

	@Operation(summary = "My reminder settings")
	@GetMapping("/me/notification-prefs")
	Prefs get(@AuthenticationPrincipal CurrentUser user) {
		return prefs.of(user.userId());
	}

	@Operation(summary = "Turn SMS reminders on or off (lesson and deadline reminders; codes and receipts always come)")
	@PutMapping("/me/notification-prefs")
	@Transactional
	Prefs put(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody Body body) {
		if (Boolean.TRUE.equals(body.whatsapp())) {
			throw new BusinessRuleException("whatsapp-unavailable", "WhatsApp reminders are coming in the next release.");
		}
		Prefs next = new Prefs(body.sms(), false);
		prefs.save(user.userId(), next);
		audit.record("notification-prefs.update", "user", user.userId(), null, java.util.Map.of("sms", next.sms()));
		return next;
	}

	record Body(@NotNull Boolean sms, Boolean whatsapp) {
	}
}
