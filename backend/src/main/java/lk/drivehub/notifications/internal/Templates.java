package lk.drivehub.notifications.internal;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.config.BusinessZone;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Renders SMS templates from {@code notifications/templates_<locale>.properties}. */
@Component
class Templates {

	static final List<String> LOCALES = List.of("en", "si", "ta");
	static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z]+)}");

	private final Map<String, Properties> byLocale = new LinkedHashMap<>();
	private final BusinessZone zone;

	Templates(BusinessZone zone) {
		this.zone = zone;
		for (String l : LOCALES) {
			Properties p = new Properties();
			try (Reader r = new InputStreamReader(new ClassPathResource("notifications/templates_" + l + ".properties").getInputStream(),
					StandardCharsets.UTF_8)) {
				p.load(r);
			}
			catch (IOException e) {
				throw new IllegalStateException("Missing SMS templates for " + l, e);
			}
			byLocale.put(l, p);
		}
	}

	Set<String> keys(String locale) {
		return byLocale.get(locale).stringPropertyNames();
	}

	String raw(String key, String locale) {
		String t = byLocale.getOrDefault(locale, byLocale.get("en")).getProperty(key);
		if (t == null) {
			t = byLocale.get("en").getProperty(key);
		}
		if (t == null) {
			throw new IllegalArgumentException("Unknown SMS template '" + key + "'");
		}
		return t;
	}

	String render(String key, String locale, Map<String, Object> params) {
		String l = LOCALES.contains(locale) ? locale : "en";
		Matcher m = PLACEHOLDER.matcher(raw(key, l));
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			String name = m.group(1);
			if (!params.containsKey(name)) {
				throw new IllegalArgumentException("SMS template '" + key + "' needs {" + name + "}");
			}
			m.appendReplacement(out, Matcher.quoteReplacement(format(params.get(name), l, params)));
		}
		m.appendTail(out);
		return out.toString();
	}

	private String format(Object v, String locale, Map<String, Object> params) {
		Locale loc = Locale.forLanguageTag(locale + "-LK");
		return switch (v) {
			case null -> "";
			case Sms.Phrase p -> render(p.key(), locale, params);
			case BigDecimal amount -> money(amount);
			case Instant t -> DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", loc).format(t.atZone(zone.id()));
			case LocalDate d -> DateTimeFormatter.ofPattern("d MMM yyyy", loc).format(d);
			case LocalTime t -> DateTimeFormatter.ofPattern("HH:mm", loc).format(t);
			default -> v.toString();
		};
	}

	/** Whole rupees with thousands separators, as the app shows them: 12,500. */
	static String money(BigDecimal amount) {
		NumberFormat f = NumberFormat.getIntegerInstance(Locale.ENGLISH);
		f.setGroupingUsed(true);
		return f.format(amount.setScale(0, java.math.RoundingMode.HALF_UP));
	}
}
