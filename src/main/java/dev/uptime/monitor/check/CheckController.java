package dev.uptime.monitor.check;

import java.util.List;

import dev.uptime.monitor.target.TargetNotFoundException;
import dev.uptime.monitor.target.TargetRepository;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.data.domain.Limit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CheckController {

	private final TargetRepository targets;

	private final CheckResultRepository results;

	public CheckController(TargetRepository targets, CheckResultRepository results) {
		this.targets = targets;
		this.results = results;
	}

	/** The latest checks of one target, newest first. */
	@GetMapping("/api/targets/{id}/checks")
	public List<CheckResultResponse> latest(@PathVariable Long id,
			@RequestParam(defaultValue = "50") @Min(1) @Max(1000) int limit) {
		if (!targets.existsById(id)) {
			throw new TargetNotFoundException(id);
		}
		return results.findByTargetIdOrderByCheckedAtDesc(id, Limit.of(limit))
			.stream()
			.map(CheckResultResponse::from)
			.toList();
	}

}
