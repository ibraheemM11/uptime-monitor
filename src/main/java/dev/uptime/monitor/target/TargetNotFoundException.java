package dev.uptime.monitor.target;

public class TargetNotFoundException extends RuntimeException {

	public TargetNotFoundException(Long id) {
		super("Target " + id + " was not found");
	}

}
