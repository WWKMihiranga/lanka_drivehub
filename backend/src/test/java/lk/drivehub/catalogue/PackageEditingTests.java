package lk.drivehub.catalogue;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import lk.drivehub.shared.persistence.UuidBytes;
import lk.drivehub.support.Api;
import lk.drivehub.support.ApiTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Packages page "Add package" and "Edit" (owner only). Each test removes what it adds. */
@ApiTest
class PackageEditingTests {

	static final String LDA = Api.id("sch-01").toString();
	static final String NAME = "Car — automatic, weekend";

	@Autowired
	MockMvc mvc;

	@Autowired
	Api api;

	@Autowired
	JdbcTemplate jdbc;

	static String body(String name, int lessons, String price) {
		return """
				{"cls":"B","name":"%s","transmission":"auto","lessons":%d,"theoryHours":6,"durationWeeks":10,"price":%s,
				 "instalments":true,"trialVehicle":true,"popular":false}""".formatted(name, lessons, price);
	}

	@Test
	void theOwnerAddsAPackageAndItShowsOnThePublicProfile() throws Exception {
		var owner = api.signIn(Api.OWNER);
		try {
			var created = mvc.perform(owner.auth(post("/api/v1/schools/" + LDA + "/packages")).contentType(MediaType.APPLICATION_JSON)
					.content(body(NAME, 12, "41000")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value(NAME))
				.andExpect(jsonPath("$.visible").value(true))
				.andReturn();
			String id = Api.read(created, "$.id");
			mvc.perform(get("/api/v1/public/schools/lanka-drive-academy")).andExpect(jsonPath("$.packages[*].name", hasItem(NAME)));

			mvc.perform(owner.auth(put("/api/v1/schools/" + LDA + "/packages/" + id)).contentType(MediaType.APPLICATION_JSON)
					.content(body(NAME, 14, "43500")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.lessons").value(14))
				.andExpect(jsonPath("$.price").value(43500));
			mvc.perform(get("/api/v1/public/schools/lanka-drive-academy"))
				.andExpect(jsonPath("$.packages[?(@.id == '" + id + "')].price", hasItem(43500)));
		}
		finally {
			jdbc.update("DELETE FROM training_package WHERE school_id = ? AND name = ?", UuidBytes.of(Api.id("sch-01")), NAME);
		}
	}

	@Test
	void eachFieldIsChecked() throws Exception {
		var owner = api.signIn(Api.OWNER);
		expectBad(owner, body(" ", 12, "41000"), "name");
		expectBad(owner, body(NAME, 0, "41000"), "lessons");
		expectBad(owner, body(NAME, 12, "0"), "price");
		expectBad(owner, body(NAME, 12, "41000.50"), "price");
		expectBad(owner, body(NAME, 12, "41000").replace("\"durationWeeks\":10", "\"durationWeeks\":0"), "durationWeeks");
	}

	@Test
	void onlyTheOwnerSetsPackagesNotTheFrontDesk() throws Exception {
		mvc.perform(api.signIn(Api.FRONT_DESK).auth(post("/api/v1/schools/" + LDA + "/packages")).contentType(MediaType.APPLICATION_JSON)
				.content(body(NAME, 12, "41000")))
			.andExpect(status().isForbidden());
	}

	private void expectBad(Api.Session who, String body, String parameter) throws Exception {
		mvc.perform(who.auth(post("/api/v1/schools/" + LDA + "/packages")).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.parameter").value(parameter));
	}
}
