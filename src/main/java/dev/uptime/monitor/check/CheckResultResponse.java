package dev.uptime.monitor.check;

import java.time.Instant;

public record CheckResultResponse(Long id, Instant checkedAt, CheckStatus status, Integer httpStatus,
		int responseTimeMs, String error) {

	static CheckResultResponse from(CheckResult result) {
		return new CheckResultResponse(result.getId(), result.getCheckedAt(), result.getStatus(),
				result.getHttpStatus(), result.getResponseTimeMs(), result.getError());
	}

}
