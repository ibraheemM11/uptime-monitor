package dev.uptime.monitor.check;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Keeps the check_results table from growing forever. One check a minute is over 500 000 rows a year. */
@Component
public class CheckRetention {

	private static final Logger log = LoggerFactory.getLogger(CheckRetention.class);

	private final CheckResultRepository results;

	private final MonitorProperties properties;

	public CheckRetention(CheckResultRepository results, MonitorProperties properties) {
		this.results = results;
		this.properties = properties;
	}

	/** Every night at 03:15, when traffic is lowest. */
	@Scheduled(cron = "0 15 3 * * *")
	public void deleteOldResults() {
		int deleted = results.deleteOlderThan(Instant.now().minus(properties.retention()));
		log.info("Deleted {} check result(s) older than {}", deleted, properties.retention());
	}

}
