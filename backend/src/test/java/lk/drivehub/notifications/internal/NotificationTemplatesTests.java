package lk.drivehub.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;

import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.config.BusinessZone;
import lk.drivehub.shared.jobs.Thresholds;

import org.junit.jupiter.api.Test;

/** Unit tests: every SMS exists in English, Sinhala and Tamil with the same placeholders, and renders. */
class NotificationTemplatesTests {

	final Templates templates = new Templates(new BusinessZone(ZoneId.of("Asia/Colombo")));

	@Test
	void everyTemplateExistsInAllThreeLanguagesWithTheSamePlaceholders() {
		Set<String> en = templates.keys("en");
		assertThat(en).contains("auth.otp", "payment.receipt", "lesson.reminder.24h", "deadline.permit", "alert.vehicle-document.expired");
		for (String locale : Templates.LOCALES) {
			assertThat(templates.keys(locale)).as(locale).isEqualTo(en);
			for (String key : en) {
				assertThat(placeholders(templates.raw(key, locale))).as(locale + " " + key).isEqualTo(placeholders(templates.raw(key, "en")));
			}
		}
	}

	@Test
	void rendersAmountsDatesAndPhrasesInTheMessageLanguage() {
		Instant lesson = Instant.parse("2026-11-18T02:30:00Z"); // 08:00 in Colombo
		String en = templates.render("lesson.reminder.24h", "en", Map.of("school", "Lanka Drive", "when", lesson, "instructor", "Chandani",
				"cutoff", 12));
		assertThat(en).isEqualTo("Lanka Drive: reminder, your lesson is on Wed 18 Nov, 08:00 with Chandani. To cancel free, do it at least 12 hours before.");
		assertThat(templates.render("payment.receipt", "si", Map.of("ref", "R-1", "amount", new BigDecimal("12500.00"), "school", "LDA")))
			.contains("12,500").contains("R-1").startsWith("රිසිට්පත");
		assertThat(templates.render("enrolment.reminder.step", "ta", Map.of("school", "LDA", "step", new Sms.Phrase("step.trial"), "phone", "011")))
			.contains("DMT செயல்முறைத் தேர்வு");
		assertThat(templates.render("deadline.permit", "en", Map.of("school", "LDA", "date", LocalDate.of(2026, 12, 1), "days", 14)))
			.contains("1 Dec 2026 (14 days)");
	}

	@Test
	void aMissingParameterIsABugNotABlankSms() {
		assertThatThrownBy(() -> templates.render("payment.receipt", "en", Map.of("ref", "R-1"))).hasMessageContaining("{amount}");
		assertThatThrownBy(() -> templates.render("no.such.template", "en", Map.of())).hasMessageContaining("Unknown");
	}

	@Test
	void reminderStepsPickTheStepADateIsIn() {
		int[] steps = { 30, 14, 3 };
		assertThat(Thresholds.step(31, steps)).isEmpty();
		assertThat(Thresholds.step(30, steps)).hasValue(30);
		assertThat(Thresholds.step(15, steps)).hasValue(30);
		assertThat(Thresholds.step(10, steps)).hasValue(14);
		assertThat(Thresholds.step(0, steps)).hasValue(3);
		assertThat(Thresholds.step(-1, steps)).isEmpty();
	}

	private static Set<String> placeholders(String template) {
		Set<String> out = new TreeSet<>();
		Matcher m = Templates.PLACEHOLDER.matcher(template);
		while (m.find()) {
			out.add(m.group(1));
		}
		return out;
	}
}
