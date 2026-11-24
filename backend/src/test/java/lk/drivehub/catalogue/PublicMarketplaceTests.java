package lk.drivehub.catalogue;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasKey;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import lk.drivehub.support.ApiTest;
import lk.drivehub.devdata.DemoIds;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The public marketplace against the demo catalogue. Expected values are what the approved
 * frontend shows today with its local seed (src/lib/seed.ts + SchoolSearch filter logic), so a
 * failure here means the API would change what users see.
 */
@ApiTest
class PublicMarketplaceTests {

	static final String LDA = DemoIds.of("sch-01").toString();

	@Autowired
	MockMvc mvc;

	@Test
	void listsActiveSchoolsInFeaturedOrderWithCardData() throws Exception {
		mvc.perform(get("/api/v1/public/schools"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(7)))
			.andExpect(jsonPath("$[*].slug", not(hasItems("pearl-city-heavy-vehicles"))))
			.andExpect(jsonPath("$[0].id").value(LDA))
			.andExpect(jsonPath("$[0].name").value("Lanka Drive Academy"))
			.andExpect(jsonPath("$[0].languages", contains("si", "en", "ta")))
			.andExpect(jsonPath("$[0].classes", contains("B", "A", "B1")))
			.andExpect(jsonPath("$[0].photos", contains("womanAtWheel", "whiteSedan", "cone")))
			.andExpect(jsonPath("$[0].plan").value("growth"))
			.andExpect(jsonPath("$[0].rating").value(4.8))
			.andExpect(jsonPath("$[0].fromPrice.all").value(18500))
			.andExpect(jsonPath("$[0].fromPrice.B").value(38500))
			.andExpect(jsonPath("$[0].pin.lat").value(6.872))
			.andExpect(jsonPath("$[0].serviceTowns", hasItems("Nugegoda", "Kottawa", "Maharagama")))
			.andExpect(jsonPath("$[1].slug").value("green-lane-driving-school"))
			.andExpect(jsonPath("$[0].appliedAt").exists());
	}

	@Test
	void townFilterMatchesHomeTownBranchesAndNearbyTowns() throws Exception {
		// Kelaniya: Kelani (home town) + Lagoon Side (Negombo is in the same area). Pending Pearl City is hidden.
		mvc.perform(get("/api/v1/public/schools").param("town", "Kelaniya").param("sort", "rating"))
			.andExpect(jsonPath("$[*].slug", contains("lagoon-side-driving-school", "kelani-motor-training")));
		// Kottawa: Lanka Drive (has a Kottawa branch) + Green Lane (Maharagama is nearby).
		mvc.perform(get("/api/v1/public/schools").param("town", "Kottawa"))
			.andExpect(jsonPath("$[*].slug", contains("lanka-drive-academy", "green-lane-driving-school")));
	}

	@Test
	void otherFiltersAndSorts() throws Exception {
		mvc.perform(get("/api/v1/public/schools").param("cls", "C"))
			.andExpect(jsonPath("$[*].slug", contains("kelani-motor-training")));
		mvc.perform(get("/api/v1/public/schools").param("cls", "A").param("sort", "price"))
			.andExpect(jsonPath("$[0].slug").value("green-lane-driving-school"))
			.andExpect(jsonPath("$[0].fromPrice.A").value(15500));
		mvc.perform(get("/api/v1/public/schools").param("lang", "ta"))
			.andExpect(jsonPath("$", hasSize(4)));
		mvc.perform(get("/api/v1/public/schools").param("female", "true"))
			.andExpect(jsonPath("$[*].femaleInstructors", everyItem(is(true))))
			.andExpect(jsonPath("$", hasSize(4)));
		mvc.perform(get("/api/v1/public/schools").param("sort", "pass"))
			.andExpect(jsonPath("$[0].passRate").value(86));
	}

	@Test
	void rejectsUnknownFilterValues() throws Exception {
		mvc.perform(get("/api/v1/public/schools").param("cls", "Z"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invalid-parameter"))
			.andExpect(jsonPath("$.parameter").value("cls"));
	}

	@Test
	void profileHasBranchesInstructorsAndPackagesButNoLicenceDetails() throws Exception {
		mvc.perform(get("/api/v1/public/schools/lanka-drive-academy"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.school.id").value(LDA))
			.andExpect(jsonPath("$.branches[*].name", contains("Nugegoda (main)", "Kottawa")))
			.andExpect(jsonPath("$.instructors", hasSize(4)))
			.andExpect(jsonPath("$.instructors[1].name").value("Chandani Perera"))
			.andExpect(jsonPath("$.instructors[0]", not(hasKey("licenceNo"))))
			.andExpect(jsonPath("$.instructors[0]", not(hasKey("licenceExpiry"))))
			.andExpect(jsonPath("$.packages[*].name", contains("Car — manual", "Car — automatic", "Motorcycle", "Three-wheeler")))
			.andExpect(jsonPath("$.packages[1].popular").value(true))
			.andExpect(jsonPath("$.packages[1].price").value(44000));
	}

	@Test
	void pendingAndUnknownSchoolsAreNotFound() throws Exception {
		mvc.perform(get("/api/v1/public/schools/pearl-city-heavy-vehicles")).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/public/schools/no-such-school"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("not-found"));
	}

	@Test
	void reviewsNewestFirstAndFilterableByClass() throws Exception {
		mvc.perform(get("/api/v1/public/schools/lanka-drive-academy/reviews"))
			.andExpect(jsonPath("$", hasSize(6)))
			.andExpect(jsonPath("$[0].author").value("Mohamed R."))
			.andExpect(jsonPath("$[0].text").exists());
		mvc.perform(get("/api/v1/public/schools/lanka-drive-academy/reviews").param("cls", "A"))
			.andExpect(jsonPath("$[*].cls", everyItem(is("A"))));
	}

	@Test
	void featuredReviewsAreTheLatestAcrossSchools() throws Exception {
		mvc.perform(get("/api/v1/public/reviews/featured"))
			.andExpect(jsonPath("$", hasSize(6)))
			.andExpect(jsonPath("$[*].schoolName", everyItem(is("Lanka Drive Academy"))));
	}

	@Test
	void homeStats() throws Exception {
		mvc.perform(get("/api/v1/public/stats"))
			.andExpect(jsonPath("$.activeSchools").value(7))
			.andExpect(jsonPath("$.avgPassRate").value(81))
			.andExpect(jsonPath("$.carFrom").value(34500))
			.andExpect(jsonPath("$.classes.A.manualFrom").value(16000))
			.andExpect(jsonPath("$.classes.A.autoFrom").value(15500))
			.andExpect(jsonPath("$.classes.B.autoFrom").value(41500))
			.andExpect(jsonPath("$.classes.C.manualFrom").value(68000))
			.andExpect(jsonPath("$.classes.C.autoFrom").doesNotExist())
			.andExpect(jsonPath("$.classes.C.avgLessons").value(20));
	}

	@Test
	void leadsAreValidatedAndStored() throws Exception {
		mvc.perform(post("/api/v1/public/leads").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Kamal Perera\",\"school\":\"Kamal Driving\",\"phone\":\"077 123 4567\",\"town\":\"Matara\"}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").exists());
		mvc.perform(post("/api/v1/public/leads").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"\",\"school\":\"X\",\"phone\":\"abc\",\"town\":\"Matara\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors", hasSize(2)));
	}
}
