package dev.uptime.monitor;

import org.springframework.boot.SpringApplication;

/** Runs the application without Docker, on a temporary database that is emptied on every restart. */
public class LocalUptimeMonitorApplication {

	public static void main(String[] args) {
		SpringApplication.from(UptimeMonitorApplication::main).with(EmbeddedPostgresConfiguration.class).run(args);
	}

}
