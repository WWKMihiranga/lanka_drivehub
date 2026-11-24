package lk.drivehub.notification;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

/**
 * Dev tool (no SMS provider yet): what was delivered to each phone. Exists only with
 * {@code drivehub.dev-tools=true}. Behind the gateway: http://localhost/api/v1/notifications/dev/inbox
 */
@RestController
@RequestMapping("/api/v1/notifications/dev")
@ConditionalOnProperty(name = "drivehub.dev-tools", havingValue = "true")
class DevInboxController {

	record Delivery(String messageId, String phone, String kind, String template, String status, int attempts, String error, String text,
			Instant receivedAt, Instant sentAt) {
	}

	private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");

	private final JdbcTemplate jdbc;

	DevInboxController(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@GetMapping("/messages")
	List<Delivery> messages(@RequestParam(required = false) String phone, @RequestParam(defaultValue = "100") int limit) {
		String where = phone == null || phone.isBlank() ? "" : "WHERE phone = ? ";
		Object[] args = phone == null || phone.isBlank() ? new Object[] { Math.max(1, Math.min(limit, 500)) }
				: new Object[] { phone, Math.max(1, Math.min(limit, 500)) };
		return jdbc.query("""
				SELECT message_id, phone, kind, template, status, attempts, last_error, text, received_at, sent_at
				FROM sms_message\s""" + where + "ORDER BY received_at DESC LIMIT ?",
				(rs, i) -> new Delivery(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6),
						rs.getString(7), rs.getString(8), instant(rs.getTimestamp(9)), instant(rs.getTimestamp(10))),
				args);
	}

	@GetMapping(value = "/inbox", produces = MediaType.TEXT_HTML_VALUE)
	String inbox(@RequestParam(required = false) String phone) {
		var fmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm:ss").withZone(COLOMBO);
		StringBuilder rows = new StringBuilder();
		for (Delivery d : messages(phone, 200)) {
			rows.append("<li><div class=\"meta\">").append(HtmlUtils.htmlEscape(d.phone())).append(" · ").append(fmt.format(d.receivedAt()))
				.append(" · ").append(HtmlUtils.htmlEscape(String.valueOf(d.template()))).append(" · <b>").append(d.status()).append("</b>")
				.append(d.error() == null ? "" : " (" + HtmlUtils.htmlEscape(d.error()) + ")").append("</div><p>")
				.append(HtmlUtils.htmlEscape(d.text())).append("</p></li>");
		}
		return """
				<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
				<meta http-equiv="refresh" content="5"><title>SMS inbox (notification-service)</title><style>
				:root{color-scheme:light dark;--bg:#f6f7fb;--card:#fff;--muted:#667;--line:#dde}
				@media (prefers-color-scheme:dark){:root{--bg:#14161f;--card:#1d2030;--muted:#99a;--line:#2b2f44}}
				body{margin:0;padding:16px;background:var(--bg);font:15px/1.45 system-ui,sans-serif}
				h1{font-size:18px;margin:0 0 4px}.sub{color:var(--muted);margin:0 0 16px}
				ul{list-style:none;margin:0;padding:0;max-width:760px}li{background:var(--card);border:1px solid var(--line);border-radius:12px;padding:10px 14px;margin:0 0 10px}
				.meta{color:var(--muted);font-size:13px}p{margin:6px 0 0;white-space:pre-wrap;overflow-wrap:anywhere}
				</style></head><body><h1>SMS inbox</h1><p class="sub">Delivered by notification-service · refreshes every 5 s</p><ul>"""
				+ rows + "</ul></body></html>";
	}

	private static Instant instant(Timestamp t) {
		return t == null ? null : t.toInstant();
	}
}
