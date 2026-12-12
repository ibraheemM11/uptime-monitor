package dev.uptime.monitor.stats;

import java.time.Instant;

import dev.uptime.monitor.check.CheckStatus;

/** One row of the overview: the latest status of a target and its key figures for the period. */
public record TargetOverview(Long id, String name, String url, boolean enabled, CheckStatus currentStatus,
		Instant lastCheckedAt, Double uptimePercent, Integer avgResponseMs) {

}
