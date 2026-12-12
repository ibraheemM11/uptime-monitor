package dev.uptime.monitor.stats;

import java.time.Instant;

/**
 * An unbroken run of DOWN checks. It starts at the first failed check and ends at the first successful one
 * after it; endedAt is null while the target is still down.
 */
public record Incident(Instant startedAt, Instant endedAt, boolean ongoing, long durationSeconds,
		long failedChecks, String firstError) {

}
