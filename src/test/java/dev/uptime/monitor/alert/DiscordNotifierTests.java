package dev.uptime.monitor.alert;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import dev.uptime.monitor.check.MonitorProperties;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DiscordNotifierTests {

	final AlertMessage down = new AlertMessage(AlertType.DOWN, "Shop", "https://shop.example", "Connection refused",
			Instant.parse("2026-12-12T10:00:00Z"));

	@Test
	void withoutWebhookNothingIsSent() {
		DiscordNotifier notifier = new DiscordNotifier(properties("  "));

		assertThat(notifier.isConfigured()).isFalse();
		assertThat(notifier.send(down)).isEqualTo("Discord webhook is not configured");
	}

	@Test
	@SuppressWarnings("unchecked")
	void downAlertIsARedCard() {
		Map<String, Object> embed = ((List<Map<String, Object>>) DiscordNotifier.payload(down).get("embeds")).getFirst();

		assertThat(embed.get("title")).isEqualTo("🔴 Shop is down");
		assertThat(embed.get("description")).isEqualTo("Connection refused");
		assertThat(embed.get("color")).isEqualTo(0xD23C3C);
		assertThat(embed.get("timestamp")).isEqualTo("2026-12-12T10:00:00Z");
	}

	@Test
	void durationsReadNaturally() {
		assertThat(AlertService.describe(Duration.ofSeconds(42))).isEqualTo("42 seconds");
		assertThat(AlertService.describe(Duration.ofSeconds(60))).isEqualTo("1 minute");
		assertThat(AlertService.describe(Duration.ofMinutes(17))).isEqualTo("17 minutes");
		assertThat(AlertService.describe(Duration.ofMinutes(135))).isEqualTo("2 h 15 min");
	}

	private static MonitorProperties properties(String webhookUrl) {
		return new MonitorProperties(Duration.ofSeconds(5), Duration.ofSeconds(10), "test", Duration.ofDays(90),
				new MonitorProperties.Alerts(2, webhookUrl));
	}

}
