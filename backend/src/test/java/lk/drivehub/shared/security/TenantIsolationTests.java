package lk.drivehub.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Phase 9: Lanka Drive Academy's owner, with a valid token, calls every school-scoped endpoint for
 * another school (with that school's real ids and valid bodies, so only the tenant check can
 * stop it) and must get 403 or 404, never data or a change. The guard test fails when a new
 * school-scoped endpoint is added without a case here.
 */
@ApiTest
class TenantIsolationTests {

	static final UUID OTHER = Api.id("sch-02");

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping mappings;

	static final String PACKAGE = """
			{"cls":"B","name":"Cross tenant","transmission":"manual","lessons":10,"theoryHours":4,"durationWeeks":8,"price":30000}""";

	static final String VEHICLE = """
			{"branchId":"{branchId}","reg":"XT 0001","model":"Cross Tenant","cls":"B","transmission":"manual",
			 "revenueExpiry":"2030-01-31","insuranceExpiry":"2030-01-31","emissionExpiry":"2030-01-31"}""";

	static final String BRANCH = """
			{"name":"Cross Tenant","address":"1 Main St","town":"Kandy","hours":"","location":"7.29, 80.63"}""";

	static final String INSTRUCTOR = """
			{"branchId":"{branchId}","name":"Cross Tenant","gender":"male","licenceNo":"XT-0001","licenceExpiry":"2030-01-31","years":1,
			 "languages":["si"],"classes":["B"]}""";

	/** "METHOD pattern" -> request body (null = none). Ids are filled in from the other school's data. */
	static final Map<String, String> CASES = new LinkedHashMap<>();
	static {
		CASES.put("GET /api/v1/schools/{schoolId}/portal", null);
		CASES.put("PUT /api/v1/schools/{schoolId}/settings", "{\"cancelCutoffHours\":24}");
		CASES.put("PATCH /api/v1/schools/{schoolId}/profile", "{\"tagline\":\"Hacked\"}");
		CASES.put("PATCH /api/v1/schools/{schoolId}/packages/{packageId}", "{\"visible\":false}");
		CASES.put("POST /api/v1/schools/{schoolId}/packages", PACKAGE);
		CASES.put("PUT /api/v1/schools/{schoolId}/packages/{packageId}", PACKAGE);
		CASES.put("PATCH /api/v1/schools/{schoolId}/vehicles/{vehicleId}", "{\"status\":\"maintenance\"}");
		CASES.put("DELETE /api/v1/schools/{schoolId}/vehicles/{vehicleId}", null);
		CASES.put("POST /api/v1/schools/{schoolId}/branches", BRANCH);
		CASES.put("PUT /api/v1/schools/{schoolId}/branches/{branchId}", BRANCH);
		CASES.put("POST /api/v1/schools/{schoolId}/staff", "{\"name\":\"Cross Tenant\",\"phone\":\"077 000 0402\",\"role\":\"front_desk\"}");
		CASES.put("PUT /api/v1/schools/{schoolId}/staff/{staffId}", "{\"name\":\"Cross Tenant\",\"role\":\"accountant\"}");
		CASES.put("DELETE /api/v1/schools/{schoolId}/staff/{staffId}", null);
		CASES.put("POST /api/v1/schools/{schoolId}/instructors", INSTRUCTOR);
		CASES.put("PUT /api/v1/schools/{schoolId}/instructors/{instructorId}", INSTRUCTOR);
		CASES.put("DELETE /api/v1/schools/{schoolId}/instructors/{instructorId}", null);
		CASES.put("PUT /api/v1/schools/{schoolId}/enrolments/{enrolmentId}/instructor", "{\"instructorId\":\"{instructorId}\"}");
		CASES.put("PUT /api/v1/schools/{schoolId}/enrolments/{enrolmentId}/package", "{\"packageId\":\"{packageId}\"}");
		CASES.put("POST /api/v1/schools/{schoolId}/enrolments/{enrolmentId}/cancel", "{\"reason\":\"Cross tenant\"}");
		CASES.put("POST /api/v1/schools/{schoolId}/payments/{paymentId}/refund", "{\"reason\":\"Cross tenant\"}");
		CASES.put("POST /api/v1/schools/{schoolId}/enrolments/{enrolmentId}/result", "{\"test\":\"written\",\"passed\":false}");
		CASES.put("POST /api/v1/schools/{schoolId}/appointments",
				"{\"type\":\"medical\",\"enrolmentId\":\"{enrolmentId}\",\"start\":\"2030-03-07T04:30:00Z\"}");
		CASES.put("PUT /api/v1/schools/{schoolId}/students/{studentId}", "{\"name\":\"Cross Tenant\"}");
		CASES.put("GET /api/v1/admin/schools/{schoolId}/licence-rules", null);
		CASES.put("PUT /api/v1/admin/schools/{schoolId}/licence-rules", "{\"noviceMonthlyCap\":1}");
		CASES.put("POST /api/v1/schools/{schoolId}/vehicles", VEHICLE);
		CASES.put("PUT /api/v1/schools/{schoolId}/vehicles/{vehicleId}", VEHICLE);
		CASES.put("POST /api/v1/schools/{schoolId}/enrolments",
				"{\"name\":\"Cross Tenant\",\"phone\":\"077 000 0401\",\"packageId\":\"{packageId}\",\"deposit\":0,\"method\":\"cash\"}");
		CASES.put("POST /api/v1/schools/{schoolId}/enrolments/{enrolmentId}/payments", "{\"amount\":100,\"method\":\"cash\"}");
		CASES.put("POST /api/v1/schools/{schoolId}/enrolments/{enrolmentId}/reminder", null);
		CASES.put("POST /api/v1/schools/{schoolId}/enrolments/{enrolmentId}/stage", "{\"to\":\"written\"}");
		CASES.put("POST /api/v1/schools/{schoolId}/leave/{leaveId}/decision", "{\"approve\":true}");
		CASES.put("POST /api/v1/schools/{schoolId}/lessons",
				"{\"enrolmentId\":\"{enrolmentId}\",\"start\":\"2030-03-05T04:30:00Z\",\"vehicleId\":\"{vehicleId}\"}");
		CASES.put("POST /api/v1/schools/{schoolId}/payments/reminders", null);
		// Not tenant-scoped by membership: admin only, and the student's own consents.
		CASES.put("POST /api/v1/admin/schools/{schoolId}/status", "{\"status\":\"suspended\"}");
		CASES.put("PUT /api/v1/me/consents/{schoolId}", "{\"share\":false}");
	}

	@Test
	void everySchoolScopedEndpointHasAnIsolationCase() {
		Set<String> scoped = new TreeSet<>();
		mappings.getHandlerMethods().keySet().forEach(info -> info.getPatternValues().stream().filter(p -> p.contains("{schoolId}"))
			.forEach(p -> info.getMethodsCondition().getMethods().forEach(m -> scoped.add(m.name() + " " + p))));
		assertThat(CASES.keySet()).containsExactlyInAnyOrderElementsOf(scoped);
	}

	@Test
	void anotherSchoolsOwnerGetsNothingAndChangesNothing() throws Exception {
		var owner = api.signIn(Api.OWNER);
		Map<String, String> ids = otherSchoolIds();
		String before = fingerprint();
		for (var c : CASES.entrySet()) {
			String[] parts = c.getKey().split(" ", 2);
			String path = fill(parts[1], ids);
			var req = owner.auth(request(HttpMethod.valueOf(parts[0]), path));
			if (c.getValue() != null) {
				req.contentType(MediaType.APPLICATION_JSON).content(fill(c.getValue(), ids));
			}
			int status = mvc.perform(req).andReturn().getResponse().getStatus();
			assertThat(status).as(c.getKey()).isIn(403, 404);
		}
		assertThat(fingerprint()).as("the other school's data").isEqualTo(before);
	}

	@Test
	void idOnlyEndpointsCheckTheTenantOfTheRecord() throws Exception {
		Map<String, String> ids = otherSchoolIds();
		var desk = api.signIn(Api.FRONT_DESK);
		var chandani = api.signIn(Api.INSTRUCTOR);
		var dilini = api.signIn("072 564 8768");
		assertThat(status(desk.auth(request(HttpMethod.POST, "/api/v1/events/" + ids.get("eventId") + "/cancel")))).isIn(403, 404);
		assertThat(status(desk.auth(request(HttpMethod.POST, "/api/v1/events/" + ids.get("eventId") + "/reschedule"))
			.contentType(MediaType.APPLICATION_JSON).content("{\"start\":\"2030-03-08T04:30:00Z\"}"))).isIn(403, 404);
		assertThat(status(desk.auth(request(HttpMethod.POST, "/api/v1/events/" + ids.get("eventId") + "/result"))
			.contentType(MediaType.APPLICATION_JSON).content("{\"passed\":true}"))).isIn(403, 404);
		assertThat(status(dilini.auth(request(HttpMethod.POST, "/api/v1/me/enrolments/" + ids.get("enrolmentId") + "/review"))
			.contentType(MediaType.APPLICATION_JSON).content("{\"rating\":1,\"text\":\"Cross tenant review text\"}"))).isIn(403, 404);
		assertThat(status(desk.auth(request(HttpMethod.POST, "/api/v1/events/" + ids.get("eventId") + "/attendance"))
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"no_show\"}"))).isIn(403, 404);
		assertThat(status(chandani.auth(request(HttpMethod.POST, "/api/v1/instructor/me/lessons/" + ids.get("eventId") + "/complete"))
			.contentType(MediaType.APPLICATION_JSON).content("{\"skills\":{\"mirrors\":5}}"))).isIn(403, 404);
		assertThat(status(dilini.auth(request(HttpMethod.GET, "/api/v1/me/enrolments/" + ids.get("enrolmentId") + "/slots?date=2030-03-05"))))
			.isIn(403, 404);
		assertThat(status(dilini.auth(request(HttpMethod.POST, "/api/v1/me/payments")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"enrolmentId\":\"" + ids.get("enrolmentId") + "\",\"amount\":100}"))).isIn(403, 404);
	}

	/* ------------------------------------------------------------------ */

	private int status(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b) throws Exception {
		return mvc.perform(b).andReturn().getResponse().getStatus();
	}

	private Map<String, String> otherSchoolIds() {
		byte[] s = UuidBytes.of(OTHER);
		Map<String, String> ids = new LinkedHashMap<>();
		ids.put("schoolId", OTHER.toString());
		ids.put("packageId", one("SELECT id FROM training_package WHERE school_id = ? LIMIT 1", s));
		ids.put("vehicleId", one("SELECT id FROM vehicle WHERE school_id = ? LIMIT 1", s));
		ids.put("branchId", one("SELECT id FROM branch WHERE school_id = ? LIMIT 1", s));
		ids.put("instructorId", one("SELECT id FROM instructor WHERE school_id = ? AND active LIMIT 1", s));
		ids.put("paymentId", one("SELECT id FROM payment WHERE school_id = ? AND status = 'paid' LIMIT 1", s));
		ids.put("staffId", staffId(s));
		ids.put("studentId", one("SELECT student_id FROM enrolment WHERE school_id = ? AND status = 'active' LIMIT 1", s));
		ids.put("enrolmentId", one("SELECT id FROM enrolment WHERE school_id = ? AND status = 'active' LIMIT 1", s));
		ids.put("eventId", one("SELECT id FROM calendar_event WHERE school_id = ? AND status = 'scheduled' AND start_at > UTC_TIMESTAMP() LIMIT 1", s));
		String leave = jdbc.query("SELECT l.id FROM instructor_leave l JOIN instructor i ON i.id = l.instructor_id WHERE i.school_id = ? LIMIT 1",
				(rs, i) -> UuidBytes.from(rs.getBytes(1)).toString(), s).stream().findFirst().orElse(null);
		if (leave == null) {
			UUID id = UUID.randomUUID();
			byte[] instructor = jdbc.queryForObject("SELECT id FROM instructor WHERE school_id = ? LIMIT 1", byte[].class, s);
			jdbc.update("""
					INSERT INTO instructor_leave (id, instructor_id, school_id, leave_date, status, created_at, updated_at)
					VALUES (?, ?, ?, '2030-03-06', 'requested', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", UuidBytes.of(id), instructor, s);
			leave = id.toString();
		}
		ids.put("leaveId", leave);
		return ids;
	}

	/** The other school's office staff (the demo has none), added here so the staff endpoints have a real target. */
	private String staffId(byte[] school) {
		var found = jdbc.query("SELECT id FROM staff_member WHERE school_id = ? AND role = 'front_desk' AND active LIMIT 1",
				(rs, i) -> UuidBytes.from(rs.getBytes(1)).toString(), school);
		if (!found.isEmpty()) {
			return found.get(0);
		}
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO staff_member (id, school_id, display_name, phone, role, active, created_at, updated_at)
				VALUES (?, ?, 'Other Desk', '+94770000403', 'front_desk', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", UuidBytes.of(id), school);
		return id.toString();
	}

	private String one(String sql, byte[] school) {
		return UuidBytes.from(jdbc.queryForObject(sql, byte[].class, school)).toString();
	}

	/** A cheap checksum of what the requests above could change at the other school. */
	private String fingerprint() {
		byte[] s = UuidBytes.of(OTHER);
		return jdbc.queryForObject("""
				SELECT CONCAT_WS('|',
				  (SELECT CONCAT(status, tagline) FROM school WHERE id = ?),
				  (SELECT CONCAT(cancel_cutoff_hours, deposit_percent) FROM school_settings WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(CONCAT(visible, name, price, lessons) ORDER BY id) FROM training_package WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(CONCAT(status, reg, model, HEX(branch_id)) ORDER BY id) FROM vehicle WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(CONCAT(d.doc_type, d.expiry) ORDER BY d.vehicle_id, d.doc_type) FROM vehicle_document d JOIN vehicle v ON v.id = d.vehicle_id WHERE v.school_id = ?),
				  (SELECT COUNT(*) FROM enrolment WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(stage ORDER BY id) FROM enrolment WHERE school_id = ?),
				  (SELECT COUNT(*) FROM payment WHERE school_id = ?),
				  (SELECT COUNT(*) FROM calendar_event WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(l.status ORDER BY l.id) FROM instructor_leave l JOIN instructor i ON i.id = l.instructor_id WHERE i.school_id = ?),
				  (SELECT COUNT(*) FROM notification_outbox WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(CONCAT(name, address, lat, hours) ORDER BY id) FROM branch WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(CONCAT(display_name, role, active) ORDER BY id) FROM staff_member WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(CONCAT(name, licence_no, active, licence_expiry) ORDER BY id) FROM instructor WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(CONCAT(status, total, paid, HEX(instructor_id), HEX(package_id)) ORDER BY id) FROM enrolment WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(status ORDER BY id) FROM payment WHERE school_id = ?),
				  (SELECT COUNT(*) FROM membership WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(CONCAT(start_at, status) ORDER BY id) FROM calendar_event WHERE school_id = ?),
				  (SELECT GROUP_CONCAT(CONCAT(s.name, s.town) ORDER BY s.id) FROM student s JOIN enrolment e ON e.student_id = s.id WHERE e.school_id = ?),
				  (SELECT COUNT(*) FROM licence_rule WHERE school_id = ?),
				  (SELECT COUNT(*) FROM review WHERE school_id = ?))""", String.class, s, s, s, s, s, s, s, s, s, s, s, s, s, s, s, s, s, s, s, s, s);
	}

	private static String fill(String template, Map<String, String> ids) {
		String out = template;
		for (var e : ids.entrySet()) {
			out = out.replace("{" + e.getKey() + "}", e.getValue());
		}
		return out;
	}
}
