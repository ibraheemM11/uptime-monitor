package dev.uptime.monitor.alert;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import dev.uptime.monitor.check.HttpChecker;
import dev.uptime.monitor.check.MonitorProperties;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Posts alerts to a Discord channel through an incoming webhook. The webhook URL contains a secret token, so it
 * is read from configuration and never logged.
 */
@Component
public class DiscordNotifier {

	private static final int RED = 0xD23C3C;

	private static final int GREEN = 0x1F9D55;

	/** Waits longer than this are not worth holding a check thread for; the alert is marked as not delivered. */
	private static final Duration MAX_RATE_LIMIT_WAIT = Duration.ofSeconds(5);

	private final RestClient client;

	private final String webhookUrl;

	public DiscordNotifier(MonitorProperties properties) {
		this.webhookUrl = properties.alerts().discordConfigured() ? properties.alerts().discordWebhookUrl().trim()
				: null;
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
		requestFactory.setReadTimeout(Duration.ofSeconds(10));
		this.client = RestClient.builder().requestFactory(requestFactory).build();
	}

	public boolean isConfigured() {
		return webhookUrl != null;
	}

	/** @return null when Discord accepted the message, otherwise a short reason why it was not delivered */
	public String send(AlertMessage alert) {
		if (!isConfigured()) {
			return "Discord webhook is not configured";
		}
		Map<String, Object> body = payload(alert);
		try {
			for (int attempt = 1;; attempt++) {
				Reply reply = client.post()
					.uri(URI.create(webhookUrl))
					.contentType(MediaType.APPLICATION_JSON)
					.body(body)
					.exchange((request, response) -> new Reply(response.getStatusCode().value(),
							response.getHeaders().getFirst("Retry-After")));
				if (reply.status() >= 200 && reply.status() < 300) {
					return null;
				}
				// 429 Too Many Requests: Discord says how long to wait. Try once more if the wait is short.
				Duration wait = reply.retryAfter();
				if (reply.status() == 429 && attempt == 1 && wait != null && wait.compareTo(MAX_RATE_LIMIT_WAIT) <= 0) {
					Thread.sleep(wait);
					continue;
				}
				return "Discord answered with status " + reply.status();
			}
		}
		catch (RestClientException | IllegalArgumentException ex) {
			return "Could not reach Discord: " + HttpChecker.describe(ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return "Interrupted while waiting to retry";
		}
	}

	/** Discord's message format: one "embed", a card with a coloured edge. */
	static Map<String, Object> payload(AlertMessage alert) {
		boolean down = alert.type() == AlertType.DOWN;
		String title = (down ? "🔴 " + alert.targetName() + " is down" : "🟢 " + alert.targetName() + " is back up");
		return Map.of(
				"username", "Uptime Monitor",
				"embeds", List.of(Map.of(
						"title", title.length() <= 256 ? title : title.substring(0, 256),
						"description", alert.message(),
						"color", down ? RED : GREEN,
						"fields", List.of(Map.of("name", "URL", "value", alert.targetUrl())),
						"timestamp", alert.at().toString())));
	}

	private record Reply(int status, String retryAfterHeader) {

		Duration retryAfter() {
			try {
				return retryAfterHeader == null ? null
						: Duration.ofMillis((long) (Double.parseDouble(retryAfterHeader) * 1000));
			}
			catch (NumberFormatException ex) {
				return null;
			}
		}

	}

}
