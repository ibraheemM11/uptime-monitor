package dev.uptime.monitor.demo;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A pretend service to show outages on demand: monitor /demo/health, then switch it off with /demo/toggle and
 * watch the alert arrive. Turned off with monitor.demo-enabled=false.
 */
@RestController
@RequestMapping("/demo")
@ConditionalOnBooleanProperty(name = "monitor.demo-enabled", matchIfMissing = true)
public class DemoController {

	/** AtomicBoolean: the status page and the check runner read and write it from different threads. */
	private final AtomicBoolean healthy = new AtomicBoolean(true);

	@GetMapping("/health")
	public ResponseEntity<Map<String, String>> health() {
		return healthy.get() ? ResponseEntity.ok(Map.of("status", "UP"))
				: ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("status", "DOWN"));
	}

	@GetMapping("/state")
	public Map<String, Boolean> state() {
		return Map.of("healthy", healthy.get());
	}

	@PostMapping("/toggle")
	public synchronized Map<String, Boolean> toggle() {
		boolean now = !healthy.get();
		healthy.set(now);
		return Map.of("healthy", now);
	}

}
