package lk.drivehub.billing.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.shared.persistence.UuidBytes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.json.JsonMapper;

/**
 * PayHere server-to-server notification (notify_url). Every call is stored in
 * {@code gateway_notification}; only correctly signed ones change a payment.
 * status_code: 2 success, 0 pending, -1 cancelled, -2 failed, -3 charged back.
 */
@Tag(name = "Webhooks")
@RestController
@ConditionalOnBean(PayHereGateway.class)
class PayHereWebhookController {

	private static final Logger log = LoggerFactory.getLogger(PayHereWebhookController.class);

	private final PayHereGateway payhere;
	private final BillingService billing;
	private final JdbcTemplate jdbc;
	private final JsonMapper json;
	private final Clock clock;

	PayHereWebhookController(PayHereGateway payhere, BillingService billing, JdbcTemplate jdbc, JsonMapper json, Clock clock) {
		this.payhere = payhere;
		this.billing = billing;
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
	}

	@Operation(summary = "PayHere notify_url")
	@PostMapping(path = "/webhooks/payhere", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
	@Transactional
	ResponseEntity<Void> notify(@RequestParam Map<String, String> p) {
		boolean ok = payhere.validNotification(p);
		jdbc.update("""
				INSERT INTO gateway_notification (id, provider, order_id, payload, signature_ok, received_at)
				VALUES (?, 'payhere', ?, ?, ?, ?)""", UuidBytes.of(UUID.randomUUID()), p.get("order_id"), json.writeValueAsString(p), ok,
				Timestamp.from(clock.instant()));
		if (!ok) {
			log.warn("Rejected PayHere notification with a bad signature for order {}", p.get("order_id"));
			return ResponseEntity.badRequest().build();
		}
		UUID paymentId = UUID.fromString(p.get("order_id"));
		switch (p.getOrDefault("status_code", "")) {
			case "2" -> billing.complete(paymentId, PayHereGateway.method(p.get("method")), p.get("payment_id"));
			case "-1", "-2" -> billing.fail(paymentId);
			default -> log.info("PayHere status {} for {}: no change", p.get("status_code"), paymentId);
		}
		return ResponseEntity.ok().build();
	}
}
