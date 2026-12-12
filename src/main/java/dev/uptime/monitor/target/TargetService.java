package dev.uptime.monitor.target;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class TargetService {

	private final TargetRepository targets;

	public TargetService(TargetRepository targets) {
		this.targets = targets;
	}

	@Transactional(readOnly = true)
	public List<TargetResponse> findAll() {
		return targets.findAll(Sort.by("id")).stream().map(TargetResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public TargetResponse findById(Long id) {
		return TargetResponse.from(getTarget(id));
	}

	public TargetResponse create(TargetRequest request) {
		// PostgreSQL stores microseconds, so truncate to return exactly what is saved.
		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		Target target = new Target(request.name(), request.url(), request.intervalSeconds(),
				request.expectedStatus(), request.enabled(), now);
		return TargetResponse.from(targets.save(target));
	}

	public TargetResponse update(Long id, TargetRequest request) {
		Target target = getTarget(id);
		target.update(request.name(), request.url(), request.intervalSeconds(), request.expectedStatus(),
				request.enabled());
		return TargetResponse.from(target);
	}

	public void delete(Long id) {
		targets.delete(getTarget(id));
	}

	private Target getTarget(Long id) {
		return targets.findById(id).orElseThrow(() -> new TargetNotFoundException(id));
	}

}
