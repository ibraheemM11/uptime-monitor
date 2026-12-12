package dev.uptime.monitor.check;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.uptime.monitor.target.Target;
import dev.uptime.monitor.target.TargetRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Finds the targets that are due, checks them in parallel and stores the results. */
@Component
public class CheckRunner {

	private static final Logger log = LoggerFactory.getLogger(CheckRunner.class);

	private final TargetRepository targets;

	private final CheckResultRepository results;

	private final HttpChecker checker;

	private final TransactionTemplate transaction;

	private final ApplicationEventPublisher events;

	public CheckRunner(TargetRepository targets, CheckResultRepository results, HttpChecker checker,
			TransactionTemplate transaction, ApplicationEventPublisher events) {
		this.targets = targets;
		this.results = results;
		this.checker = checker;
		this.transaction = transaction;
		this.events = events;
	}

	/**
	 * fixedDelay: the next round starts only when this one has finished, so two rounds never check the same
	 * target at the same time.
	 */
	@Scheduled(fixedDelayString = "${monitor.poll-interval:10s}", initialDelayString = "${monitor.poll-interval:10s}")
	public void runDueChecks() {
		List<Target> due = targets.findDue();
		if (due.isEmpty()) {
			return;
		}
		log.info("Checking {} target(s)", due.size());
		// One virtual thread per target: a target that hangs until its timeout does not delay the others.
		// close() at the end of the try block waits until every check is done.
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			for (Target target : due) {
				executor.submit(() -> checkAndSave(target.getId(), target.getUrl()));
			}
		}
	}

	private void checkAndSave(Long targetId, String url) {
		try {
			// The network call happens outside the transaction, so no database connection is held while waiting.
			CheckOutcome outcome = checker.check(url);
			Instant checkedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
			transaction.executeWithoutResult(status -> targets.findById(targetId).ifPresent(target -> {
				// The target may have been deleted while it was being checked; then there is nothing to save.
				CheckResult result = results.save(new CheckResult(target, checkedAt, outcome));
				target.markChecked(checkedAt);
				log.debug("{} {} -> {} ({} ms)", target.getName(), url, result.getStatus(), outcome.responseTimeMs());
			}));
			// Announced after the result is saved. The runner does not know who listens (today: the alerts).
			events.publishEvent(new CheckCompleted(targetId));
		}
		catch (RuntimeException ex) {
			log.warn("Could not check target {} ({})", targetId, url, ex);
		}
	}

}
