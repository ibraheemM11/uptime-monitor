package dev.uptime.monitor.alert;

import java.time.Duration;
import java.util.List;

import dev.uptime.monitor.check.CheckCompleted;
import dev.uptime.monitor.check.CheckResult;
import dev.uptime.monitor.check.CheckResultRepository;
import dev.uptime.monitor.check.CheckStatus;
import dev.uptime.monitor.check.MonitorProperties;
import dev.uptime.monitor.target.Target;
import dev.uptime.monitor.target.TargetRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Decides after every check whether something changed that people should hear about:
 * <ul>
 * <li>DOWN: the last {@code failureThreshold} checks all failed and no DOWN alert is open yet.</li>
 * <li>RECOVERED: a check succeeded while a DOWN alert is open.</li>
 * </ul>
 * One outage therefore gives exactly one DOWN and one RECOVERED alert, however many checks fail in between.
 */
@Service
public class AlertService {

	private static final Logger log = LoggerFactory.getLogger(AlertService.class);

	private final TargetRepository targets;

	private final CheckResultRepository results;

	private final AlertRepository alerts;

	private final DiscordNotifier discord;

	private final TransactionTemplate transaction;

	private final int failureThreshold;

	public AlertService(TargetRepository targets, CheckResultRepository results, AlertRepository alerts,
			DiscordNotifier discord, TransactionTemplate transaction, MonitorProperties properties) {
		this.targets = targets;
		this.results = results;
		this.alerts = alerts;
		this.discord = discord;
		this.transaction = transaction;
		this.failureThreshold = Math.max(1, properties.alerts().failureThreshold());
	}

	@EventListener
	public void onCheckCompleted(CheckCompleted event) {
		// Decide and store in one short transaction; send to Discord after it, so a slow Discord never holds
		// a database connection.
		NewAlert alert = transaction.execute(status -> decide(event.targetId()));
		if (alert != null) {
			deliver(alert);
		}
	}

	/** An alert that has been stored but not sent yet. */
	private record NewAlert(Long id, AlertMessage message) {

	}

	private NewAlert decide(Long targetId) {
		Target target = targets.findById(targetId).orElse(null);
		if (target == null) {
			return null;
		}
		List<CheckResult> latest = results.findByTargetIdOrderByCheckedAtDesc(targetId, Limit.of(failureThreshold));
		if (latest.isEmpty()) {
			return null;
		}
		CheckResult last = latest.getFirst();
		boolean alertOpen = target.getAlertedDownSince() != null;

		if (!alertOpen && latest.size() == failureThreshold
				&& latest.stream().allMatch(result -> result.getStatus() == CheckStatus.DOWN)) {
			target.markAlertedDown(latest.getLast().getCheckedAt());
			return save(new Alert(target, AlertType.DOWN, last.getCheckedAt(), last.getError()));
		}
		if (alertOpen && last.getStatus() == CheckStatus.UP) {
			Duration downtime = Duration.between(target.getAlertedDownSince(), last.getCheckedAt());
			target.clearAlertedDown();
			return save(new Alert(target, AlertType.RECOVERED, last.getCheckedAt(),
					"Was down for " + describe(downtime)));
		}
		return null;
	}

	private NewAlert save(Alert alert) {
		alerts.save(alert);
		log.info("Alert {}: {} ({})", alert.getType(), alert.getTarget().getName(), alert.getMessage());
		return new NewAlert(alert.getId(), new AlertMessage(alert.getType(), alert.getTarget().getName(),
				alert.getTarget().getUrl(), alert.getMessage(), alert.getCreatedAt()));
	}

	private void deliver(NewAlert alert) {
		String error = discord.send(alert.message());
		if (error != null) {
			log.warn("Alert for {} was not delivered: {}", alert.message().targetName(), error);
		}
		transaction.executeWithoutResult(
				status -> alerts.findById(alert.id()).ifPresent(stored -> stored.recordDelivery(error)));
	}

	static String describe(Duration duration) {
		long seconds = Math.max(0, duration.toSeconds());
		if (seconds < 60) {
			return seconds + " seconds";
		}
		long minutes = Math.round(seconds / 60.0);
		if (minutes < 60) {
			return minutes + (minutes == 1 ? " minute" : " minutes");
		}
		return minutes / 60 + " h " + minutes % 60 + " min";
	}

}
