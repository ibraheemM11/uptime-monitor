package dev.uptime.monitor.stats;

import java.time.Instant;

/**
 * Uptime and response times for one target over one period. Response times only count checks that got an
 * HTTP response; a timeout says nothing about how fast the server is. Fields are null when there is no data.
 */
public record TargetStats(Long targetId, String period, Instant from, Instant to, long totalChecks, long upChecks,
		Double uptimePercent, Integer avgResponseMs, Integer p95ResponseMs, Integer minResponseMs,
		Integer maxResponseMs) {

}
