package dev.uptime.monitor.check;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateExpiredException;

import javax.net.ssl.SSLHandshakeException;

import org.junit.jupiter.api.Test;

import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit tests for turning exception chains into readable error messages. No Spring, no network. */
class HttpCheckerTests {

	@Test
	void networkErrors() {
		assertThat(describe(new UnknownHostException("x"))).isEqualTo("DNS lookup failed: host not found");
		assertThat(describe(new HttpConnectTimeoutException("x"))).isEqualTo("Connection timed out");
		assertThat(describe(new HttpTimeoutException("x"))).isEqualTo("No response before the timeout");
		assertThat(describe(new ConnectException())).isEqualTo("Connection refused");
	}

	@Test
	void certificateErrors() {
		assertThat(describe(tls(new CertificateExpiredException("NotAfter: 2015"))))
			.isEqualTo("TLS error: certificate has expired");
		assertThat(describe(tls(new CertificateException("unable to find valid certification path to requested target"))))
			.isEqualTo("TLS error: certificate is not trusted (self-signed or unknown issuer)");
		assertThat(describe(tls(new CertificateException("No subject alternative DNS name matching x found."))))
			.isEqualTo("TLS error: certificate does not match the host name");
	}

	@Test
	void longMessagesAreShortened() {
		assertThat(describe(new IllegalStateException("x".repeat(1000)))).hasSize(500);
	}

	private static String describe(Exception cause) {
		return HttpChecker.describe(new ResourceAccessException("I/O error", new java.io.IOException(cause)));
	}

	private static SSLHandshakeException tls(Exception cause) {
		SSLHandshakeException ex = new SSLHandshakeException("PKIX path validation failed");
		ex.initCause(cause);
		return ex;
	}

}
