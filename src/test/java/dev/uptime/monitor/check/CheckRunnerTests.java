package dev.uptime.monitor.check;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import dev.uptime.monitor.IntegrationTest;
import dev.uptime.monitor.target.Target;
import dev.uptime.monitor.target.TargetRepository;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checks real HTTP endpoints served by a small local test server, so every kind of failure can be produced on
 * demand, without depending on the internet.
 */
@IntegrationTest
class CheckRunnerTests {

	static HttpServer server;

	static String baseUrl;

	@Autowired
	CheckRunner runner;

	@Autowired
	TargetRepository targets;

	@Autowired
	CheckResultRepository results;

	@Autowired
	MockMvc mvc;

	@BeforeAll
	static void startTestServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		server.createContext("/ok", exchange -> respond(exchange, 200));
		server.createContext("/error", exchange -> respond(exchange, 500));
		server.createContext("/created", exchange -> respond(exchange, 201));
		server.createContext("/slow", exchange -> {
			sleep(3000); // longer than the 1 s read timeout of the tests
			respond(exchange, 200);
		});
		server.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
		server.start();
		baseUrl = "http://localhost:" + server.getAddress().getPort();
	}

	@AfterAll
	static void stopTestServer() {
		server.stop(0);
	}

	@BeforeEach
	void emptyTables() {
		targets.deleteAll(); // check_results are removed by ON DELETE CASCADE
	}

	@Test
	void respondingTargetIsUp() {
		Target target = save("OK", baseUrl + "/ok", 200);

		runner.runDueChecks();

		CheckResult result = onlyResult(target);
		assertThat(result.getStatus()).isEqualTo(CheckStatus.UP);
		assertThat(result.getHttpStatus()).isEqualTo(200);
		assertThat(result.getError()).isNull();
		assertThat(result.getResponseTimeMs()).isNotNegative();
		assertThat(targets.findById(target.getId()).orElseThrow().getLastCheckedAt()).isNotNull();
	}

	@Test
	void wrongStatusCodeIsDown() {
		Target target = save("Error", baseUrl + "/error", 200);

		runner.runDueChecks();

		CheckResult result = onlyResult(target);
		assertThat(result.getStatus()).isEqualTo(CheckStatus.DOWN);
		assertThat(result.getHttpStatus()).isEqualTo(500);
		assertThat(result.getError()).isEqualTo("Expected status 200 but got 500");
	}

	@Test
	void expectedStatusOtherThan200IsUp() {
		Target target = save("Created", baseUrl + "/created", 201);

		runner.runDueChecks();

		assertThat(onlyResult(target).getStatus()).isEqualTo(CheckStatus.UP);
	}

	@Test
	void slowResponseIsDownWithTimeout() {
		Target target = save("Slow", baseUrl + "/slow", 200);

		runner.runDueChecks();

		CheckResult result = onlyResult(target);
		assertThat(result.getStatus()).isEqualTo(CheckStatus.DOWN);
		assertThat(result.getHttpStatus()).isNull();
		assertThat(result.getError()).isEqualTo("No response before the timeout");
	}

	@Test
	void closedPortIsDownWithConnectionRefused() throws IOException {
		Target target = save("Closed port", "http://localhost:" + unusedPort() + "/", 200);

		runner.runDueChecks();

		CheckResult result = onlyResult(target);
		assertThat(result.getStatus()).isEqualTo(CheckStatus.DOWN);
		assertThat(result.getError()).isEqualTo("Connection refused");
	}

	@Test
	void unknownHostIsDownWithDnsError() {
		// .invalid is reserved and can never resolve (RFC 2606), so this fails the same way everywhere.
		Target target = save("No such host", "http://no-such-host.invalid/", 200);

		runner.runDueChecks();

		CheckResult result = onlyResult(target);
		assertThat(result.getStatus()).isEqualTo(CheckStatus.DOWN);
		assertThat(result.getError()).isEqualTo("DNS lookup failed: host not found");
	}

	@Test
	void slowTargetDoesNotDelayTheOthers() {
		save("Slow 1", baseUrl + "/slow?1", 200);
		save("Slow 2", baseUrl + "/slow?2", 200);
		save("Slow 3", baseUrl + "/slow?3", 200);

		long start = System.nanoTime();
		runner.runDueChecks();
		long millis = (System.nanoTime() - start) / 1_000_000;

		// Three 1 s timeouts one after another would take over 3 s; in parallel they take about 1 s.
		assertThat(results.count()).isEqualTo(3);
		assertThat(millis).isLessThan(2500);
	}

	@Test
	void targetIsNotCheckedAgainBeforeItsIntervalHasPassed() {
		Target target = save("OK", baseUrl + "/ok", 200);

		runner.runDueChecks();
		runner.runDueChecks();

		assertThat(results.findByTargetIdOrderByCheckedAtDesc(target.getId(), Limit.unlimited())).hasSize(1);
	}

	@Test
	void targetIsCheckedAgainWhenItsIntervalHasPassed() {
		Target target = save("OK", baseUrl + "/ok", 200);
		runner.runDueChecks();
		Target checked = targets.findById(target.getId()).orElseThrow();
		checked.markChecked(Instant.now().minus(61, ChronoUnit.SECONDS));
		targets.save(checked);

		runner.runDueChecks();

		assertThat(results.findByTargetIdOrderByCheckedAtDesc(target.getId(), Limit.unlimited())).hasSize(2);
	}

	@Test
	void disabledTargetIsNotChecked() {
		targets.save(new Target("Off", baseUrl + "/ok", 60, 200, false, Instant.now()));

		runner.runDueChecks();

		assertThat(results.count()).isZero();
	}

	@Test
	void historyEndpointReturnsNewestFirst() throws Exception {
		Target target = save("OK", baseUrl + "/ok", 200);
		runner.runDueChecks();
		Target checked = targets.findById(target.getId()).orElseThrow();
		checked.markChecked(Instant.now().minus(61, ChronoUnit.SECONDS));
		targets.save(checked);
		runner.runDueChecks();

		List<CheckResult> stored = results.findByTargetIdOrderByCheckedAtDesc(target.getId(), Limit.unlimited());
		mvc.perform(get("/api/targets/{id}/checks", target.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].id").value(stored.get(0).getId()))
			.andExpect(jsonPath("$[0].status").value("UP"))
			.andExpect(jsonPath("$[0].httpStatus").value(200));
		mvc.perform(get("/api/targets/{id}/checks?limit=1", target.getId())).andExpect(jsonPath("$", hasSize(1)));
		mvc.perform(get("/api/targets/{id}/checks?limit=0", target.getId())).andExpect(status().isBadRequest());
		mvc.perform(get("/api/targets/999999/checks")).andExpect(status().isNotFound());
	}

	@Test
	void deletingTargetDeletesItsHistory() {
		Target target = save("OK", baseUrl + "/ok", 200);
		runner.runDueChecks();
		assertThat(results.count()).isEqualTo(1);

		targets.deleteById(target.getId());

		assertThat(results.count()).isZero();
	}

	private Target save(String name, String url, int expectedStatus) {
		return targets.save(new Target(name, url, 60, expectedStatus, true, Instant.now()));
	}

	private CheckResult onlyResult(Target target) {
		List<CheckResult> all = results.findByTargetIdOrderByCheckedAtDesc(target.getId(), Limit.unlimited());
		assertThat(all).hasSize(1);
		return all.getFirst();
	}

	private static int unusedPort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
	}

	private static void respond(HttpExchange exchange, int status) throws IOException {
		exchange.sendResponseHeaders(status, -1);
		exchange.close();
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

}
