package dev.uptime.monitor.alert;

import java.time.Instant;

/** Everything needed to tell people about an alert, copied out of the database so it can be sent without it. */
public record AlertMessage(AlertType type, String targetName, String targetUrl, String message, Instant at) {

}
