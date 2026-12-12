package dev.uptime.monitor;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Full application on the embedded PostgreSQL. The scheduler is off, so tests decide exactly when checks run.
 * Every test class with the same settings reuses one Spring context, which keeps the suite fast.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = { "monitor.scheduling-enabled=false", "monitor.read-timeout=1s" })
@AutoConfigureMockMvc
@Import(EmbeddedPostgresConfiguration.class)
public @interface IntegrationTest {

}
