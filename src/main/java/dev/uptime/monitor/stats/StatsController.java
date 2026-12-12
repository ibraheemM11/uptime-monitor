package dev.uptime.monitor.stats;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import dev.uptime.monitor.target.TargetNotFoundException;
import dev.uptime.monitor.target.TargetRepository;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatsController {

	private final TargetRepository targets;

	private final StatsRepository stats;

	public StatsController(TargetRepository targets, StatsRepository stats) {
		this.targets = targets;
		this.stats = stats;
	}

	/** Every target with its current status and figures for the period: the data behind a status page. */
	@GetMapping("/api/overview")
	public List<TargetOverview> overview(
			@RequestParam(defaultValue = "24h") @Pattern(regexp = StatsPeriod.PATTERN) String period) {
		Instant now = now();
		return stats.overview(now.minus(StatsPeriod.fromLabel(period).length()));
	}

	@GetMapping("/api/targets/{id}/stats")
	public TargetStats targetStats(@PathVariable Long id,
			@RequestParam(defaultValue = "24h") @Pattern(regexp = StatsPeriod.PATTERN) String period) {
		requireTarget(id);
		StatsPeriod statsPeriod = StatsPeriod.fromLabel(period);
		Instant now = now();
		return stats.stats(id, statsPeriod, now.minus(statsPeriod.length()), now);
	}

	/** Outages that were ongoing at some point during the period, newest first. */
	@GetMapping("/api/targets/{id}/incidents")
	public List<Incident> incidents(@PathVariable Long id,
			@RequestParam(defaultValue = "30d") @Pattern(regexp = StatsPeriod.PATTERN) String period,
			@RequestParam(defaultValue = "50") @Min(1) @Max(500) int limit) {
		requireTarget(id);
		Instant now = now();
		return stats.incidents(id, now.minus(StatsPeriod.fromLabel(period).length()), now, limit);
	}

	private void requireTarget(Long id) {
		if (!targets.existsById(id)) {
			throw new TargetNotFoundException(id);
		}
	}

	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

}
