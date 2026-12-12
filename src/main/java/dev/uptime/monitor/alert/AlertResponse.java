package dev.uptime.monitor.alert;

import java.time.Instant;

public record AlertResponse(Long id, AlertType type, Long targetId, String targetName, Instant createdAt,
		String message, boolean delivered, String deliveryError) {

	static AlertResponse from(Alert alert) {
		return new AlertResponse(alert.getId(), alert.getType(), alert.getTarget().getId(),
				alert.getTarget().getName(), alert.getCreatedAt(), alert.getMessage(), alert.isDelivered(),
				alert.getDeliveryError());
	}

}
