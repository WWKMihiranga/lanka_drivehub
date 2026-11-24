package lk.drivehub.notifications.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.domain.PhoneNumbers;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

/**
 * Local only ({@code drivehub.dev-tools=true}). With no SMS provider, this is where messages
 * "arrive": open http://localhost:8080/api/v1/dev/inbox (refreshes itself), or read
 * {@code /api/v1/dev/outbox} as JSON.
 */
@Tag(name = "Dev tools (local only)")
@RestController
@ConditionalOnProperty(name = "drivehub.dev-tools", havingValue = "true")
class DevInboxController {

	record Message(Instant createdAt, Instant sentAt, String phone, String kind, String template, String locale, String status, String note,
			String text) {
	}

	private final JdbcTemplate jdbc;
	private final ZoneId zone;

	DevInboxController(JdbcTemplate jdbc, BusinessZone zone) {
		this.jdbc = jdbc;
		this.zone = zone.id();
	}

	@Operation(summary = "Latest outbox messages, newest first")
	@GetMapping("/dev/outbox")
	List<Message> outbox(@RequestParam(required = false) String phone, @RequestParam(defaultValue = "100") int limit) {
		List<Object> args = new ArrayList<>();
		String where = "";
		if (phone != null && !phone.isBlank()) {
			where = "WHERE phone = ? ";
			args.add(PhoneNumbers.normalizeMobile(phone).orElse(phone));
		}
		args.add(Math.max(1, Math.min(limit, 500)));
		return jdbc.query("""
				SELECT created_at, sent_at, phone, kind, template_key, locale, status, last_error,
				       JSON_UNQUOTE(JSON_EXTRACT(params, '$.text'))
				FROM notification_outbox\s""" + where + "ORDER BY created_at DESC, id DESC LIMIT ?", (rs, i) -> new Message(
				instant(rs.getTimestamp(1)), instant(rs.getTimestamp(2)), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
				rs.getString(7), rs.getString(8), rs.getString(9)), args.toArray());
	}

	@Operation(summary = "The outbox as a page of phone messages")
	@GetMapping(value = "/dev/inbox", produces = MediaType.TEXT_HTML_VALUE)
	String inbox(@RequestParam(required = false) String phone) {
		var fmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm:ss").withZone(zone);
		StringBuilder rows = new StringBuilder();
		for (Message m : outbox(phone, 200)) {
			rows.append("<li class=\"").append(m.status()).append("\"><div class=\"meta\"><a href=\"?phone=")
				.append(HtmlUtils.htmlEscape(m.phone().replace("+", "%2B"))).append("\">").append(HtmlUtils.htmlEscape(m.phone())).append("</a> · ")
				.append(fmt.format(m.createdAt())).append(" · ").append(m.template()).append(" · ").append(m.kind()).append(" · <b>")
				.append(m.status()).append(m.note() == null ? "" : " (" + HtmlUtils.htmlEscape(m.note()) + ")").append("</b></div><p lang=\"")
				.append(m.locale()).append("\">").append(HtmlUtils.htmlEscape(m.text() == null ? "" : m.text())).append("</p></li>");
		}
		String filter = phone == null || phone.isBlank() ? "all phones" : HtmlUtils.htmlEscape(phone) + " · <a href=\"?\">show all</a>";
		return """
				<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
				<meta http-equiv="refresh" content="5"><title>SMS inbox (local)</title><style>
				:root{color-scheme:light dark;--bg:#f6f7fb;--card:#fff;--muted:#667;--line:#dde}
				@media (prefers-color-scheme:dark){:root{--bg:#14161f;--card:#1d2030;--muted:#99a;--line:#2b2f44}}
				body{margin:0;background:var(--bg);font:15px/1.45 system-ui,sans-serif}main{max-width:760px;margin:0 auto;padding:16px}
				h1{font-size:20px;margin:8px 0}small{color:var(--muted)}ul{list-style:none;padding:0}
				li{background:var(--card);border:1px solid var(--line);border-radius:12px;padding:10px 14px;margin:10px 0}
				li.skipped,li.failed{opacity:.6}.meta{font-size:12px;color:var(--muted)}p{margin:6px 0 0;white-space:pre-wrap}a{color:inherit}
				</style></head><body><main><h1>SMS inbox</h1><small>No SMS provider yet: these are the messages that would have been sent.
				Showing %s, newest first. Refreshes every 5 seconds.</small><ul>%s</ul></main></body></html>""".formatted(filter,
				rows.isEmpty() ? "<li>No messages yet.</li>" : rows);
	}

	private static Instant instant(Timestamp t) {
		return t == null ? null : t.toInstant();
	}
}
