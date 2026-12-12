package dev.uptime.monitor.check;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Settings under "monitor" in application.yaml. */
@ConfigurationProperties("monitor")
public record MonitorProperties(
		@DefaultValue("5s") Duration connectTimeout,
		@DefaultValue("10s") Duration readTimeout,
		@DefaultValue("UptimeMonitor/0.1") String userAgent,
		@DefaultValue("90d") Duration retention,
		@DefaultValue Alerts alerts) {

	/**
	 * @param failureThreshold how many failed checks in a row before a DOWN alert is sent. 2 means a single
	 * network blip does not wake anyone up.
	 * @param discordWebhookUrl where alerts are posted; blank means alerts are only stored
	 */
	public record Alerts(@DefaultValue("2") int failureThreshold, String discordWebhookUrl) {

		public boolean discordConfigured() {
			return discordWebhookUrl != null && !discordWebhookUrl.isBlank();
		}

	}

}
