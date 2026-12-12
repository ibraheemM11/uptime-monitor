package dev.uptime.monitor.target;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.URL;

/** The JSON a client sends to create or replace a target. Omitted optional fields get defaults. */
public record TargetRequest(
		@NotBlank @Size(max = 100) String name,
		@NotNull @Size(max = 2000) @URL(regexp = "^https?://[^\\s/]+\\S*$",
				message = "must be a valid http or https URL") String url,
		@Min(60) @Max(86400) Integer intervalSeconds,
		@Min(100) @Max(599) Integer expectedStatus,
		Boolean enabled) {

	public TargetRequest {
		intervalSeconds = intervalSeconds == null ? 60 : intervalSeconds;
		expectedStatus = expectedStatus == null ? 200 : expectedStatus;
		enabled = enabled == null || enabled;
	}

}
