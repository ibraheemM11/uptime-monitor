package dev.uptime.monitor.demo;

import dev.uptime.monitor.IntegrationTest;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class DemoTests {

	@Autowired
	MockMvc mvc;

	@Test
	void demoServiceCanBeSwitchedOffAndOn() throws Exception {
		mvc.perform(get("/demo/health")).andExpect(status().isOk());

		mvc.perform(post("/demo/toggle")).andExpect(jsonPath("$.healthy").value(false));
		mvc.perform(get("/demo/health")).andExpect(status().isServiceUnavailable());

		mvc.perform(post("/demo/toggle")).andExpect(jsonPath("$.healthy").value(true));
		mvc.perform(get("/demo/health")).andExpect(status().isOk());
	}

}
