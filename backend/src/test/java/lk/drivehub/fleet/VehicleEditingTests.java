package lk.drivehub.fleet;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Vehicles page "Add vehicle" and "Edit": the school office keeps its fleet. Each test removes what it adds. */
@ApiTest
class VehicleEditingTests {

	static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
	static final String LDA = Api.id("sch-01").toString();
	static final String BRANCH = Api.id("br-01").toString();

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	static String body(String branch, String reg, String insurance) {
		LocalDate next = LocalDate.now(COLOMBO).plusYears(1);
		return """
				{"branchId":"%s","reg":"%s","model":"Toyota Vitz","cls":"B","transmission":"auto",
				 "revenueExpiry":"%s","insuranceExpiry":"%s","emissionExpiry":"%s"}""".formatted(branch, reg, next, insurance, next);
	}

	@Test
	void theOfficeAddsAVehicleAndUpdatesItsDocuments() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String insurance = LocalDate.now(COLOMBO).plusMonths(6).toString();
		try {
			var created = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/vehicles")).contentType(MediaType.APPLICATION_JSON)
					.content(body(BRANCH, "  wp   cad-9001 ", insurance)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.reg").value("WP CAD-9001"))
				.andExpect(jsonPath("$.status").value("active"))
				.andExpect(jsonPath("$.insuranceExpiry").value(insurance))
				.andReturn();
			String id = Api.read(created, "$.id");
			mvc.perform(owner.auth(get("/api/v1/schools/" + LDA + "/portal"))).andExpect(jsonPath("$.vehicles[*].reg", hasItem("WP CAD-9001")));

			// Renewed insurance, entered by the front desk.
			String renewed = LocalDate.now(COLOMBO).plusYears(1).plusMonths(6).toString();
			mvc.perform(api.signIn(Api.FRONT_DESK).auth(put("/api/v1/schools/" + LDA + "/vehicles/" + id)).contentType(MediaType.APPLICATION_JSON)
					.content(body(BRANCH, "WP CAD-9001", renewed)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.insuranceExpiry").value(renewed));

			mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/vehicles")).contentType(MediaType.APPLICATION_JSON)
					.content(body(BRANCH, "WP CAD-9001", insurance)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("duplicate-vehicle"));
		}
		finally {
			jdbc.update("DELETE FROM vehicle WHERE school_id = ? AND reg = 'WP CAD-9001'", UuidBytes.of(Api.id("sch-01")));
		}
	}

	@Test
	void eachFieldIsChecked() throws Exception {
		var owner = api.signIn(Api.OWNER);
		String other = UuidBytes.from(jdbc.queryForObject("SELECT id FROM branch WHERE school_id = ? LIMIT 1", byte[].class,
				UuidBytes.of(Api.id("sch-02")))).toString();
		String ok = LocalDate.now(COLOMBO).plusYears(1).toString();
		expectBad(owner, body(other, "WP CAD-9002", ok), "branchId");
		expectBad(owner, body(BRANCH, "!!", ok), "reg");
		expectBad(owner, body(BRANCH, "WP CAD-9002", "2099-01-01"), "insuranceExpiry");
		expectBad(owner, body(BRANCH, "WP CAD-9002", ok).replace("\"Toyota Vitz\"", "\" \""), "model");
		expectBad(owner, body(BRANCH, "WP CAD-9002", ok).replace("\"auto\"", "\"cvt\""), "transmission");
	}

	@Test
	void instructorsCannotEditTheFleet() throws Exception {
		String ok = LocalDate.now(COLOMBO).plusYears(1).toString();
		mvc.perform(api.signIn(Api.INSTRUCTOR).auth(post("/api/v1/schools/" + LDA + "/vehicles")).contentType(MediaType.APPLICATION_JSON)
				.content(body(BRANCH, "WP CAD-9003", ok)))
			.andExpect(status().isForbidden());
	}

	private void expectBad(Api.Session who, String body, String parameter) throws Exception {
		mvc.perform(who.auth(post("/api/v1/schools/" + LDA + "/vehicles")).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.parameter").value(parameter));
	}
}
