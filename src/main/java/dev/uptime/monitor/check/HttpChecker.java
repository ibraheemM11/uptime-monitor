package dev.uptime.monitor.check;

import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.SSLException;

import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Calls a URL once and reports what happened. Never throws: every failure becomes a CheckOutcome. */
@Component
public class HttpChecker {

	private static final int MAX_ERROR_LENGTH = 500;

	private final RestClient client;

	public HttpChecker(MonitorProperties properties) {
		HttpClient httpClient = HttpClient.newBuilder()
			.connectTimeout(properties.connectTimeout())
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.readTimeout());
		this.client = RestClient.builder()
			.requestFactory(requestFactory)
			.defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
			.build();
	}

	public CheckOutcome check(String url) {
		long start = System.nanoTime();
		try {
			// exchange() hands over the raw response, so a 500 is a result to record rather than an exception.
			int status = client.get().uri(URI.create(url)).exchange((request, response) -> response.getStatusCode().value());
			return CheckOutcome.response(status, elapsedMillis(start));
		}
		catch (RestClientException | IllegalArgumentException ex) {
			return CheckOutcome.failure(describe(ex), elapsedMillis(start));
		}
	}

	/** Translates the exception chain into a short message that a support engineer can act on. */
	public static String describe(Throwable ex) {
		List<Throwable> chain = new ArrayList<>();
		for (Throwable t = ex; t != null && !chain.contains(t); t = t.getCause()) {
			chain.add(t);
		}
		String message;
		if (has(chain, UnknownHostException.class) || has(chain, UnresolvedAddressException.class)) {
			message = "DNS lookup failed: host not found";
		}
		else if (has(chain, HttpConnectTimeoutException.class)) {
			message = "Connection timed out";
		}
		else if (has(chain, HttpTimeoutException.class)) {
			message = "No response before the timeout";
		}
		else if (has(chain, SSLException.class)) {
			message = "TLS error: " + describeTls(chain);
		}
		else if (has(chain, ConnectException.class)) {
			message = "Connection refused";
		}
		else {
			Throwable root = chain.getLast();
			message = root.getClass().getSimpleName() + ": " + root.getMessage();
		}
		return message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH);
	}

	/** The three certificate problems seen most often in practice, in plain words. */
	private static String describeTls(List<Throwable> chain) {
		String messages = chain.stream().map(t -> t.getClass().getSimpleName() + " " + t.getMessage()).toList().toString();
		if (has(chain, CertificateExpiredException.class)) {
			return "certificate has expired";
		}
		if (has(chain, CertificateNotYetValidException.class)) {
			return "certificate is not valid yet";
		}
		if (messages.contains("unable to find valid certification path")) {
			return "certificate is not trusted (self-signed or unknown issuer)";
		}
		if (messages.contains("No subject alternative") || messages.contains("No name matching")) {
			return "certificate does not match the host name";
		}
		return chain.getLast().getMessage();
	}

	private static boolean has(List<Throwable> chain, Class<? extends Throwable> type) {
		return chain.stream().anyMatch(type::isInstance);
	}

	private static int elapsedMillis(long startNanos) {
		return (int) ((System.nanoTime() - startNanos) / 1_000_000);
	}

}
