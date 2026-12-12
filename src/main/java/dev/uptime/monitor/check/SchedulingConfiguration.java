package dev.uptime.monitor.check;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on the @Scheduled check loop, unless monitor.scheduling-enabled is false. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "monitor.scheduling-enabled", matchIfMissing = true)
class SchedulingConfiguration {

}
