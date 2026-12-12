package dev.uptime.monitor.alert;

import java.util.List;

import dev.uptime.monitor.check.MonitorProperties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.data.domain.Limit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/alerts")
public class AlertController {

	private final AlertRepository alerts;

	private final DiscordNotifier discord;

	private final MonitorProperties properties;

	public AlertController(AlertRepository alerts, DiscordNotifier discord, MonitorProperties properties) {
		this.alerts = alerts;
		this.discord = discord;
		this.properties = properties;
	}

	/** The latest alerts for all targets, newest first. */
	@GetMapping
	public List<AlertResponse> latest(@RequestParam(defaultValue = "20") @Min(1) @Max(200) int limit) {
		return alerts.findLatest(Limit.of(limit)).stream().map(AlertResponse::from).toList();
	}

	/** Whether alerts reach Discord. Never returns the webhook URL itself, which is a secret. */
	@GetMapping("/settings")
	public AlertSettings settings() {
		return new AlertSettings(discord.isConfigured(), properties.alerts().failureThreshold());
	}

	public record AlertSettings(boolean discordConfigured, int failureThreshold) {

	}

}
