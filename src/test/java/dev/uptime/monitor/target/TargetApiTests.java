package dev.uptime.monitor.target;

import dev.uptime.monitor.IntegrationTest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Exercises the whole chain: HTTP request, validation, service, JPA and PostgreSQL. */
@IntegrationTest
class TargetApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	TargetRepository targets;

	@BeforeEach
	void emptyTable() {
		targets.deleteAll();
	}

	@Test
	void createsTargetWithDefaultsAndReadsItBack() throws Exception {
		String location = create("Example", "https://example.com").andExpect(status().isCreated())
			.andExpect(jsonPath("$.intervalSeconds").value(60))
			.andExpect(jsonPath("$.expectedStatus").value(200))
			.andExpect(jsonPath("$.enabled").value(true))
			.andExpect(header().exists("Location"))
			.andReturn().getResponse().getHeader("Location");

		mvc.perform(get(location))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Example"))
			.andExpect(jsonPath("$.url").value("https://example.com"));
		mvc.perform(get("/api/targets")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
	}

	@Test
	void updatesTarget() throws Exception {
		create("Old name", "https://example.com");
		Long id = targets.findAll().getFirst().getId();

		mvc.perform(put("/api/targets/{id}", id).contentType(MediaType.APPLICATION_JSON).content("""
				{"name": "New name", "url": "https://example.org", "intervalSeconds": 300,
				 "expectedStatus": 204, "enabled": false}
				""")).andExpect(status().isOk());

		mvc.perform(get("/api/targets/{id}", id))
			.andExpect(jsonPath("$.name").value("New name"))
			.andExpect(jsonPath("$.url").value("https://example.org"))
			.andExpect(jsonPath("$.intervalSeconds").value(300))
			.andExpect(jsonPath("$.expectedStatus").value(204))
			.andExpect(jsonPath("$.enabled").value(false));
	}

	@Test
	void deletesTarget() throws Exception {
		create("Example", "https://example.com");
		Long id = targets.findAll().getFirst().getId();

		mvc.perform(delete("/api/targets/{id}", id)).andExpect(status().isNoContent());
		mvc.perform(get("/api/targets/{id}", id)).andExpect(status().isNotFound());
	}

	@Test
	void unknownTargetGivesNotFound() throws Exception {
		mvc.perform(get("/api/targets/999999"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Target 999999 was not found"));
		mvc.perform(delete("/api/targets/999999")).andExpect(status().isNotFound());
	}

	@Test
	void duplicateUrlGivesConflictOnCreateAndUpdate() throws Exception {
		create("First", "https://example.com").andExpect(status().isCreated());
		create("Copy", "https://example.com").andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("A target with this URL already exists"));

		create("Second", "https://example.org").andExpect(status().isCreated());
		Long second = targets.findAll().stream().filter(t -> t.getName().equals("Second")).findFirst().orElseThrow()
			.getId();
		mvc.perform(put("/api/targets/{id}", second).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\": \"Second\", \"url\": \"https://example.com\"}")).andExpect(status().isConflict());
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
			name            | {"name": " ", "url": "https://example.com"}
			url             | {"name": "A"}
			url             | {"name": "A", "url": "not a url"}
			url             | {"name": "A", "url": "ftp://example.com"}
			url             | {"name": "A", "url": "file:///etc/passwd"}
			intervalSeconds | {"name": "A", "url": "https://example.com", "intervalSeconds": 5}
			expectedStatus  | {"name": "A", "url": "https://example.com", "expectedStatus": 999}
			""")
	void invalidFieldGivesBadRequest(String field, String json) throws Exception {
		mvc.perform(post("/api/targets").contentType(MediaType.APPLICATION_JSON).content(json))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors." + field).exists());
	}

	private ResultActions create(String name, String url) throws Exception {
		return mvc.perform(post("/api/targets").contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\": \"%s\", \"url\": \"%s\"}".formatted(name, url)));
	}

}
