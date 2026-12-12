package dev.uptime.monitor.alert;

import java.time.Instant;

import dev.uptime.monitor.target.Target;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** An alert raised when a target went down or recovered. Maps to the table "alerts". */
@Entity
@Table(name = "alerts")
public class Alert {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "target_id")
	private Target target;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AlertType type;

	@Column(nullable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private String message;

	@Column(nullable = false)
	private boolean delivered;

	private String deliveryError;

	/** Required by JPA. */
	protected Alert() {
	}

	public Alert(Target target, AlertType type, Instant createdAt, String message) {
		this.target = target;
		this.type = type;
		this.createdAt = createdAt;
		this.message = message.length() <= 1000 ? message : message.substring(0, 1000);
		this.deliveryError = "Not sent yet";
	}

	/** @param error null when Discord accepted the alert, otherwise why it did not */
	public void recordDelivery(String error) {
		this.delivered = error == null;
		this.deliveryError = error == null || error.length() <= 500 ? error : error.substring(0, 500);
	}

	public Long getId() {
		return id;
	}

	public Target getTarget() {
		return target;
	}

	public AlertType getType() {
		return type;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public String getMessage() {
		return message;
	}

	public boolean isDelivered() {
		return delivered;
	}

	public String getDeliveryError() {
		return deliveryError;
	}

}
