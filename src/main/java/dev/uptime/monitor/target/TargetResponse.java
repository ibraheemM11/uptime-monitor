package dev.uptime.monitor.target;

import java.time.Instant;

/** The JSON the API returns. Kept apart from the entity so the table can change without breaking clients. */
public record TargetResponse(Long id, String name, String url, int intervalSeconds, int expectedStatus,
		boolean enabled, Instant createdAt, Instant lastCheckedAt) {

	static TargetResponse from(Target target) {
		return new TargetResponse(target.getId(), target.getName(), target.getUrl(), target.getIntervalSeconds(),
				target.getExpectedStatus(), target.isEnabled(), target.getCreatedAt(), target.getLastCheckedAt());
	}

}
