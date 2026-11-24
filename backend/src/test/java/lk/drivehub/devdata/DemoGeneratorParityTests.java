package lk.drivehub.devdata;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Java demo generator must produce exactly what the frontend's buildSeed() does for the same
 * day. The fixture is the JS output for 2026-11-16 in Asia/Colombo
 * (src/test/resources/devdata/expected-seed-2026-11-16.json, exported from drivehub-lk).
 */
class DemoGeneratorParityTests {

	static JsonNode expected;
	static DemoGenerator.Result actual;

	@BeforeAll
	static void generate() throws Exception {
		JsonMapper json = JsonMapper.builder().build();
		DemoCatalogue catalogue;
		try (InputStream in = new ClassPathResource(DemoSeeder.RESOURCE).getInputStream()) {
			catalogue = json.readValue(in, DemoCatalogue.class);
		}
		try (InputStream in = new ClassPathResource("devdata/expected-seed-2026-11-16.json").getInputStream()) {
			expected = json.readTree(in);
		}
		actual = new DemoGenerator(catalogue, ZoneId.of("Asia/Colombo")).generate(LocalDate.parse("2026-11-16"));
	}

	@Test
	void students() {
		List<Map<String, Object>> exp = new ArrayList<>();
		for (JsonNode s : expected.get("students")) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", s.get("id").asString());
			m.put("nic", s.get("nic").asString());
			m.put("dob", s.get("dob").asString());
			m.put("phone", s.get("phone").asString());
			m.put("guardian", s.has("guardian") ? s.get("guardian").get("name").asString() : null);
			exp.add(m);
		}
		List<Map<String, Object>> act = new ArrayList<>();
		for (var s : actual.students()) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", s.id());
			m.put("nic", s.nic());
			m.put("dob", s.dob().toString());
			m.put("phone", s.phone());
			m.put("guardian", s.guardian() == null ? null : s.guardian().name());
			act.add(m);
		}
		assertThat(act).containsExactlyElementsOf(exp);
	}

	@Test
	void enrolments() {
		assertThat(actual.enrolments()).hasSize(expected.get("enrolments").size());
		for (int i = 0; i < actual.enrolments().size(); i++) {
			var a = actual.enrolments().get(i);
			JsonNode e = expected.get("enrolments").get(i);
			assertThat(row(a.id, a.studentId, a.schoolId, a.packageId, a.instructorId, a.branchId, a.status, a.stage, a.createdAt,
					a.medicalDate, a.writtenDate, a.writtenAttempts, a.permitDate, a.trialDate, a.licensedDate, a.total, a.paid, a.skills))
				.as(a.id)
				.isEqualTo(row(e.get("id").asString(), e.get("studentId").asString(), e.get("schoolId").asString(),
						e.get("packageId").asString(), e.get("instructorId").asString(), e.get("branchId").asString(), e.get("status").asString(),
						e.get("stage").asString(), Instant.parse(e.get("createdAt").asString()), date(e, "medicalDate"), date(e, "writtenDate"),
						e.get("writtenAttempts").asInt(), date(e, "permitDate"), date(e, "trialDate"), date(e, "licensedDate"),
						e.get("total").asInt(), e.get("paid").asInt(), skills(e.get("skills"))));
		}
	}

	@Test
	void events() {
		assertThat(actual.events()).hasSize(expected.get("events").size());
		for (int i = 0; i < actual.events().size(); i++) {
			var a = actual.events().get(i);
			JsonNode e = expected.get("events").get(i);
			assertThat(row(a.id(), a.type(), a.start(), a.end(), a.status(), a.studentId(), a.instructorId(), a.vehicleId(), a.pickup(),
					a.focus(), a.attendees() == null ? null : a.attendees().size()))
				.as(a.id())
				.isEqualTo(row(e.get("id").asString(), e.get("type").asString(), Instant.parse(e.get("start").asString()),
						Instant.parse(e.get("end").asString()), e.get("status").asString(), text(e, "studentId"), text(e, "instructorId"),
						text(e, "vehicleId"), text(e, "pickup"), list(e.get("focus")), e.has("attendees") ? e.get("attendees").size() : null));
		}
	}

	@Test
	void payments() {
		assertThat(actual.payments()).hasSize(expected.get("payments").size());
		for (int i = 0; i < actual.payments().size(); i++) {
			var a = actual.payments().get(i);
			JsonNode e = expected.get("payments").get(i);
			assertThat(row(a.id(), a.enrolmentId(), a.amount(), a.method(), a.date(), a.status(), a.ref(), a.label()))
				.as(a.id())
				.isEqualTo(row(e.get("id").asString(), e.get("enrolmentId").asString(), e.get("amount").asInt(), e.get("method").asString(),
						Instant.parse(e.get("date").asString()), e.get("status").asString(), e.get("ref").asString(), e.get("label").asString()));
		}
	}

	private static List<Object> row(Object... xs) {
		return java.util.Arrays.asList(xs);
	}

	private static LocalDate date(JsonNode n, String f) {
		return n.has(f) && !n.get(f).isNull() ? LocalDate.parse(n.get(f).asString()) : null;
	}

	private static String text(JsonNode n, String f) {
		return n.has(f) && !n.get(f).isNull() ? n.get(f).asString() : null;
	}

	private static List<String> list(JsonNode n) {
		if (n == null || n.isNull()) {
			return null;
		}
		List<String> out = new ArrayList<>();
		n.forEach(x -> out.add(x.asString()));
		return out;
	}

	private static Map<String, Integer> skills(JsonNode n) {
		Map<String, Integer> m = new LinkedHashMap<>();
		DemoGenerator.SKILL_KEYS.forEach(k -> m.put(k, n.get(k).asInt()));
		return m;
	}
}
