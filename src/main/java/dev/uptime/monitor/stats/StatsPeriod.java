package dev.uptime.monitor.stats;

import java.time.Duration;
import java.util.Arrays;

/** The time windows statistics can be asked for, written the way a person would: 24h, 7d, 30d. */
public enum StatsPeriod {

	LAST_24_HOURS("24h", Duration.ofHours(24)),
	LAST_7_DAYS("7d", Duration.ofDays(7)),
	LAST_30_DAYS("30d", Duration.ofDays(30));

	/** Used to validate the request parameter. Must list every label above. */
	static final String PATTERN = "24h|7d|30d";

	private final String label;

	private final Duration length;

	StatsPeriod(String label, Duration length) {
		this.label = label;
		this.length = length;
	}

	public String label() {
		return label;
	}

	public Duration length() {
		return length;
	}

	static StatsPeriod fromLabel(String label) {
		return Arrays.stream(values())
			.filter(period -> period.label.equals(label))
			.findFirst()
			.orElseThrow(() -> new IllegalArgumentException("Unknown period " + label));
	}

}
