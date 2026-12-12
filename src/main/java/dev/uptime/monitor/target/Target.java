package dev.uptime.monitor.target;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A web service that should be monitored. Maps to the table "targets". */
@Entity
@Table(name = "targets")
public class Target {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private String url;

	@Column(nullable = false)
	private int intervalSeconds;

	@Column(nullable = false)
	private int expectedStatus;

	@Column(nullable = false)
	private boolean enabled;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private Instant lastCheckedAt;

	private Instant alertedDownSince;

	/** Required by JPA. */
	protected Target() {
	}

	public Target(String name, String url, int intervalSeconds, int expectedStatus, boolean enabled,
			Instant createdAt) {
		this.createdAt = createdAt;
		update(name, url, intervalSeconds, expectedStatus, enabled);
	}

	public void update(String name, String url, int intervalSeconds, int expectedStatus, boolean enabled) {
		if (!url.equals(this.url)) {
			// A new URL has never been checked, so check it on the next round.
			this.lastCheckedAt = null;
		}
		this.name = name;
		this.url = url;
		this.intervalSeconds = intervalSeconds;
		this.expectedStatus = expectedStatus;
		this.enabled = enabled;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getUrl() {
		return url;
	}

	public int getIntervalSeconds() {
		return intervalSeconds;
	}

	public int getExpectedStatus() {
		return expectedStatus;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getLastCheckedAt() {
		return lastCheckedAt;
	}

	public void markChecked(Instant checkedAt) {
		this.lastCheckedAt = checkedAt;
	}

	/** When the outage that a DOWN alert was sent for started; null when no such alert is open. */
	public Instant getAlertedDownSince() {
		return alertedDownSince;
	}

	public void markAlertedDown(Instant downSince) {
		this.alertedDownSince = downSince;
	}

	public void clearAlertedDown() {
		this.alertedDownSince = null;
	}

}
