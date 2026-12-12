package dev.uptime.monitor.alert;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import dev.uptime.monitor.IntegrationTest;
import dev.uptime.monitor.check.CheckRunner;
import dev.uptime.monitor.target.Target;
import dev.uptime.monitor.target.TargetRepository;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * Runs real checks against a local server whose status the test controls, and points the Discord webhook at the
 * same server, so it can be seen exactly what would have been posted to Discord.
 */
@IntegrationTest
class AlertTests {

	static final AtomicInteger targetStatus = new AtomicInteger(200);

	/** Status codes the fake Discord answers with, in order; 204 when the queue is empty. */
	static final Queue<Integer> webhookReplies = new ConcurrentLinkedQueue<>();

	static final List<String> webhookBodies = new CopyOnWriteArrayList<>();

	static final HttpServer server = startServer();

	@DynamicPropertySource
	static void webhook(DynamicPropertyRegistry registry) {
		registry.add("monitor.alerts.discord-webhook-url", () -> baseUrl() + "/webhook");
	}

	@Autowired
	CheckRunner runner;

	@Autowired
	TargetRepository targets;

	@Autowired
	AlertRepository alerts;

	@Autowired
	MockMvc mvc;

	@BeforeEach
	void reset() {
		targets.deleteAll();
		targetStatus.set(200);
		webhookReplies.clear();
		webhookBodies.clear();
	}

	@AfterAll
	static void stopServer() {
		server.stop(0);
	}

	@Test
	void oneOutageGivesOneDownAndOneRecoveredAlert() throws Exception {
		Target target = target();

		check(target); // UP: nothing to report
		targetStatus.set(500);
		check(target); // first failure: could be a blip, threshold is 2
		assertThat(alerts.count()).isZero();

		check(target); // second failure in a row: alert
		assertThat(webhookBodies).hasSize(1);
		assertThat(webhookBodies.getFirst()).contains("Shop is down", "Expected status 200 but got 500", baseUrl());

		check(target); // still down: no repeat
		assertThat(webhookBodies).hasSize(1);

		targetStatus.set(200);
		check(target); // back up
		assertThat(webhookBodies).hasSize(2);
		assertThat(webhookBodies.get(1)).contains("Shop is back up", "Was down for");

		mvc.perform(get("/api/alerts"))
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].type").value("RECOVERED"))
			.andExpect(jsonPath("$[0].targetName").value("Shop"))
			.andExpect(jsonPath("$[0].delivered").value(true))
			.andExpect(jsonPath("$[1].type").value("DOWN"))
			.andExpect(jsonPath("$[1].message").value("Expected status 200 but got 500"));
	}

	@Test
	void singleFailureDoesNotAlert() {
		Target target = target();
		targetStatus.set(500);
		check(target);
		targetStatus.set(200);
		check(target);

		assertThat(alerts.count()).isZero();
		assertThat(webhookBodies).isEmpty();
	}

	@Test
	void failedDeliveryIsRecorded() {
		Target target = target();
		targetStatus.set(500);
		webhookReplies.add(500);

		check(target);
		check(target);

		Alert alert = alerts.findLatest(Limit.of(1)).getFirst();
		assertThat(alert.isDelivered()).isFalse();
		assertThat(alert.getDeliveryError()).isEqualTo("Discord answered with status 500");
	}

	@Test
	void rateLimitedDeliveryIsRetriedOnce() {
		Target target = target();
		targetStatus.set(500);
		webhookReplies.add(429);

		check(target);
		check(target);

		assertThat(webhookBodies).hasSize(2); // the rejected attempt and the retry
		assertThat(alerts.findLatest(Limit.of(1)).getFirst().isDelivered()).isTrue();
	}

	@Test
	void settingsSayDiscordIsConfiguredWithoutRevealingTheUrl() throws Exception {
		mvc.perform(get("/api/alerts/settings"))
			.andExpect(jsonPath("$.discordConfigured").value(true))
			.andExpect(jsonPath("$.failureThreshold").value(2))
			.andExpect(jsonPath("$.discordWebhookUrl").doesNotExist());
	}

	private Target target() {
		return targets.save(new Target("Shop", baseUrl() + "/target", 60, 200, true, Instant.now()));
	}

	/** Makes the target due and runs one round of checks, which also evaluates alerts. */
	private void check(Target target) {
		Target stored = targets.findById(target.getId()).orElseThrow();
		stored.markChecked(null);
		targets.save(stored);
		runner.runDueChecks();
	}

	static String baseUrl() {
		return "http://localhost:" + server.getAddress().getPort();
	}

	private static HttpServer startServer() {
		try {
			HttpServer httpServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
			httpServer.createContext("/target", exchange -> respond(exchange, targetStatus.get()));
			httpServer.createContext("/webhook", exchange -> {
				webhookBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
				Integer reply = webhookReplies.poll();
				int status = reply == null ? 204 : reply;
				if (status == 429) {
					exchange.getResponseHeaders().add("Retry-After", "0.1");
				}
				respond(exchange, status);
			});
			httpServer.start();
			return httpServer;
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static void respond(HttpExchange exchange, int status) throws IOException {
		exchange.sendResponseHeaders(status, -1);
		exchange.close();
	}

}
