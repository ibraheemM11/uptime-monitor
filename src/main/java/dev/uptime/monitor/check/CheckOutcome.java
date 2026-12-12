package dev.uptime.monitor.check;

/**
 * What happened when a URL was called: either an HTTP status code, or an error if no response came back
 * (DNS failure, refused connection, timeout, TLS problem).
 */
public record CheckOutcome(Integer httpStatus, String error, int responseTimeMs) {

	public static CheckOutcome response(int httpStatus, int responseTimeMs) {
		return new CheckOutcome(httpStatus, null, responseTimeMs);
	}

	public static CheckOutcome failure(String error, int responseTimeMs) {
		return new CheckOutcome(null, error, responseTimeMs);
	}

	/** UP only if the target answered with exactly the status code it is expected to. */
	CheckStatus statusFor(int expectedStatus) {
		return httpStatus != null && httpStatus == expectedStatus ? CheckStatus.UP : CheckStatus.DOWN;
	}

	/** The error to store: the network error, or a description of a wrong status code. */
	String errorFor(int expectedStatus) {
		if (error != null || statusFor(expectedStatus) == CheckStatus.UP) {
			return error;
		}
		return "Expected status " + expectedStatus + " but got " + httpStatus;
	}

}
