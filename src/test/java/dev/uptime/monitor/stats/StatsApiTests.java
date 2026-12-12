package dev.uptime.monitor.stats;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import dev.uptime.monitor.IntegrationTest;
import dev.uptime.monitor.check.CheckOutcome;
import dev.uptime.monitor.check.CheckResult;
import dev.uptime.monitor.check.CheckResultRepository;
import dev.uptime.monitor.check.CheckRetention;
import dev.uptime.monitor.target.Target;
import dev.uptime.monitor.target.TargetRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Stores check results with known timestamps, then verifies the figures the API calculates from them. */
@IntegrationTest
class StatsApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	TargetRepository targets;

	@Autowired
	CheckResultRepository results;

	@Autowired
	CheckRetention retention;

	Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

	@BeforeEach
	void emptyTables() {
		targets.deleteAll();
	}

	@Test
	void statsWithoutChecksHaveNoPercentage() throws Exception {
		Target target = target("New", "https://example.com");

		mvc.perform(get("/api/targets/{id}/stats", target.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.period").value("24h"))
			.andExpect(jsonPath("$.totalChecks").value(0))
			.andExpect(jsonPath("$.uptimePercent").value(nullValue()))
			.andExpect(jsonPath("$.avgResponseMs").value(nullValue()));
	}

	@Test
	void uptimeCountsOnlyChecksInsideThePeriod() throws Exception {
		Target target = target("Site", "https://example.com");
		up(target, minutesAgo(10), 100);
		up(target, minutesAgo(20), 100);
		up(target, minutesAgo(30), 100);
		down(target, minutesAgo(40), "Connection refused");
		up(target, now.minus(Duration.ofDays(3)), 100); // only inside the 7-day period

		mvc.perform(get("/api/targets/{id}/stats?period=24h", target.getId()))
			.andExpect(jsonPath("$.totalChecks").value(4))
			.andExpect(jsonPath("$.upChecks").value(3))
			.andExpect(jsonPath("$.uptimePercent").value(75.0));
		mvc.perform(get("/api/targets/{id}/stats?period=7d", target.getId()))
			.andExpect(jsonPath("$.totalChecks").value(5))
			.andExpect(jsonPath("$.uptimePercent").value(80.0));
	}

	@Test
	void responseTimesIgnoreChecksWithoutAResponse() throws Exception {
		Target target = target("Site", "https://example.com");
		for (int i = 1; i <= 20; i++) {
			up(target, minutesAgo(i), i * 20); // 20, 40, ... 400 ms
		}
		// A timeout after 10 s would distort the average, so it is not counted.
		results.save(new CheckResult(target, minutesAgo(30), CheckOutcome.failure("No response before the timeout", 10_000)));

		mvc.perform(get("/api/targets/{id}/stats", target.getId()))
			.andExpect(jsonPath("$.totalChecks").value(21))
			.andExpect(jsonPath("$.avgResponseMs").value(210))
			.andExpect(jsonPath("$.minResponseMs").value(20))
			.andExpect(jsonPath("$.maxResponseMs").value(400))
			// percentile_cont interpolates: 95 % of the way through 20 values is between 380 and 400.
			.andExpect(jsonPath("$.p95ResponseMs").value(381));
	}

	@Test
	void consecutiveFailuresBecomeOneIncident() throws Exception {
		Target target = target("Site", "https://example.com");
		up(target, minutesAgo(10), 100);
		down(target, minutesAgo(9), "Connection refused");
		down(target, minutesAgo(8), "Connection refused");
		down(target, minutesAgo(7), "No response before the timeout");
		up(target, minutesAgo(6), 100);
		up(target, minutesAgo(5), 100);
		down(target, minutesAgo(2), "Expected status 200 but got 503");

		mvc.perform(get("/api/targets/{id}/incidents", target.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(2)))
			// Newest first: the target is down right now.
			.andExpect(jsonPath("$[0].ongoing").value(true))
			.andExpect(jsonPath("$[0].endedAt").value(nullValue()))
			.andExpect(jsonPath("$[0].failedChecks").value(1))
			.andExpect(jsonPath("$[0].durationSeconds").value(120))
			.andExpect(jsonPath("$[0].firstError").value("Expected status 200 but got 503"))
			// The earlier outage lasted from the first failure (9 min ago) to the recovery (6 min ago).
			.andExpect(jsonPath("$[1].ongoing").value(false))
			.andExpect(jsonPath("$[1].failedChecks").value(3))
			.andExpect(jsonPath("$[1].durationSeconds").value(180))
			.andExpect(jsonPath("$[1].firstError").value("Connection refused"));
	}

	@Test
	void incidentsThatEndedBeforeThePeriodAreLeftOut() throws Exception {
		Target target = target("Site", "https://example.com");
		down(target, now.minus(Duration.ofDays(3)), "Connection refused");
		up(target, now.minus(Duration.ofDays(3)).plusSeconds(60), 100);

		mvc.perform(get("/api/targets/{id}/incidents?period=24h", target.getId())).andExpect(jsonPath("$", hasSize(0)));
		mvc.perform(get("/api/targets/{id}/incidents?period=7d", target.getId())).andExpect(jsonPath("$", hasSize(1)));
	}

	@Test
	void incidentsAreKeptApartPerTarget() throws Exception {
		Target first = target("First", "https://example.com");
		Target second = target("Second", "https://example.org");
		down(first, minutesAgo(5), "Connection refused");
		up(second, minutesAgo(4), 100);

		mvc.perform(get("/api/targets/{id}/incidents", first.getId())).andExpect(jsonPath("$", hasSize(1)));
		mvc.perform(get("/api/targets/{id}/incidents", second.getId())).andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void overviewShowsLatestStatusOfEveryTarget() throws Exception {
		Target healthy = target("Healthy", "https://example.com");
		up(healthy, minutesAgo(2), 100);
		up(healthy, minutesAgo(1), 300);
		Target broken = target("Broken", "https://example.org");
		up(broken, minutesAgo(2), 100);
		down(broken, minutesAgo(1), "Connection refused");
		target("Never checked", "https://example.net");

		mvc.perform(get("/api/overview"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(3)))
			.andExpect(jsonPath("$[0].name").value("Healthy"))
			.andExpect(jsonPath("$[0].currentStatus").value("UP"))
			.andExpect(jsonPath("$[0].uptimePercent").value(100.0))
			.andExpect(jsonPath("$[0].avgResponseMs").value(200))
			.andExpect(jsonPath("$[1].currentStatus").value("DOWN"))
			.andExpect(jsonPath("$[1].uptimePercent").value(50.0))
			.andExpect(jsonPath("$[2].currentStatus").value(nullValue()))
			.andExpect(jsonPath("$[2].uptimePercent").value(nullValue()));
	}

	@Test
	void invalidRequestsAreRejected() throws Exception {
		Target target = target("Site", "https://example.com");

		mvc.perform(get("/api/targets/{id}/stats?period=1y", target.getId())).andExpect(status().isBadRequest());
		mvc.perform(get("/api/overview?period=week")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/targets/{id}/incidents?limit=0", target.getId())).andExpect(status().isBadRequest());
		mvc.perform(get("/api/targets/999999/stats")).andExpect(status().isNotFound());
		mvc.perform(get("/api/targets/999999/incidents")).andExpect(status().isNotFound());
	}

	@Test
	void retentionDeletesOnlyOldResults() {
		Target target = target("Site", "https://example.com");
		up(target, now.minus(Duration.ofDays(91)), 100);
		up(target, now.minus(Duration.ofDays(89)), 100);

		retention.deleteOldResults();

		assertThat(results.count()).isEqualTo(1);
	}

	private Target target(String name, String url) {
		return targets.save(new Target(name, url, 60, 200, true, now));
	}

	private void up(Target target, Instant at, int responseTimeMs) {
		results.save(new CheckResult(target, at, CheckOutcome.response(200, responseTimeMs)));
	}

	private void down(Target target, Instant at, String error) {
		results.save(new CheckResult(target, at, CheckOutcome.failure(error, 50)));
	}

	private Instant minutesAgo(int minutes) {
		return now.minus(Duration.ofMinutes(minutes));
	}

}
