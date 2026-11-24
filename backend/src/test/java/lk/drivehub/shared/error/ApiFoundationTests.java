package lk.drivehub.shared.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import lk.drivehub.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The cross-cutting HTTP contract every later endpoint relies on. */
@SpringBootTest(properties = "drivehub.cors.allowed-origins=http://localhost:3000")
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, ApiFoundationTests.Probe.class })
@ActiveProfiles("test")
class ApiFoundationTests {

	@Autowired
	MockMvc mvc;

	@Test
	void metaIsServedUnderApiV1() throws Exception {
		mvc.perform(get("/api/v1/meta"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("drivehub-api"))
			.andExpect(jsonPath("$.zone").value("Asia/Colombo"))
			.andExpect(jsonPath("$.today").exists());
	}

	@Test
	void requestIdIsEchoedOrCreated() throws Exception {
		mvc.perform(get("/api/v1/meta").header("X-Request-Id", "abc-123"))
			.andExpect(header().string("X-Request-Id", "abc-123"));
		mvc.perform(get("/api/v1/meta").header("X-Request-Id", "bad id with spaces"))
			.andExpect(header().string("X-Request-Id", org.hamcrest.Matchers.matchesPattern("[0-9a-f-]{36}")));
	}

	@Test
	void businessRuleErrorsCarryMachineReadableProblems() throws Exception {
		mvc.perform(get("/api/v1/public/test/slot"))
			.andExpect(status().isUnprocessableContent())
			.andExpect(header().string("Content-Type", MediaType.APPLICATION_PROBLEM_JSON_VALUE))
			.andExpect(jsonPath("$.type").value("https://api.drivehub.lk/problems/slot-unavailable"))
			.andExpect(jsonPath("$.code").value("slot-unavailable"))
			.andExpect(jsonPath("$.problems[0]").value("instructor_busy"))
			.andExpect(jsonPath("$.requestId").exists());
	}

	@Test
	void notFoundHidesWhetherTheRecordExists() throws Exception {
		mvc.perform(get("/api/v1/public/test/missing"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("not-found"));
	}

	@Test
	void unknownRoutesUseTheSameProblemFormat() throws Exception {
		mvc.perform(get("/api/v1/public/does-not-exist"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("not-found"))
			.andExpect(jsonPath("$.requestId").exists());
	}

	@Test
	void protectedRoutesNeedSignInAndSayWhy() throws Exception {
		mvc.perform(get("/api/v1/me/portal"))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string("Content-Type", MediaType.APPLICATION_PROBLEM_JSON_VALUE))
			.andExpect(jsonPath("$.code").value("unauthenticated"))
			.andExpect(jsonPath("$.requestId").exists());
		mvc.perform(get("/api/v1/me/portal").header("Authorization", "Bearer not-a-real-token"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void validationErrorsListTheFields() throws Exception {
		mvc.perform(post("/api/v1/public/test/validate").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation-failed"))
			.andExpect(jsonPath("$.errors[0].field").value("name"));
	}

	@Test
	void unexpectedErrorsDoNotLeakDetails() throws Exception {
		mvc.perform(get("/api/v1/public/test/boom"))
			.andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.code").value("internal-error"))
			.andExpect(jsonPath("$.detail").value("Something went wrong on our side."));
	}

	@Test
	void corsAllowsTheLocalFrontend() throws Exception {
		mvc.perform(options("/api/v1/meta")
				.header("Origin", "http://localhost:3000")
				.header("Access-Control-Request-Method", "GET"))
			.andExpect(status().isOk())
			.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
	}

	@Test
	void openApiSpecIsPublished() throws Exception {
		mvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.info.title").value("DriveHub LK API"));
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class Probe {

		@Bean
		ProbeController probeController() {
			return new ProbeController();
		}
	}

	@RestController
	static class ProbeController {

		@GetMapping("/public/test/slot")
		void slot() {
			throw new BusinessRuleException("slot-unavailable", "That slot can't be booked.",
					Map.of("problems", List.of("instructor_busy")));
		}

		@GetMapping("/public/test/missing")
		void missing() {
			throw new NotFoundException("enrolment", "x");
		}

		@GetMapping("/public/test/boom")
		void boom() {
			throw new IllegalStateException("database password is hunter2");
		}

		@PostMapping("/public/test/validate")
		void validate(@Valid @RequestBody Body body) {
		}

		record Body(@NotBlank String name) {
		}
	}
}
