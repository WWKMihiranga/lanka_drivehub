package lk.drivehub.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import lk.drivehub.TestcontainersConfiguration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Full application against MySQL with the demo data loaded (same people, lessons and payments as
 * the browser demo, generated for today). All classes with this annotation share one context and
 * one database, so tests use their own dates/records and don't assume a clean slate.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = "drivehub.seed.enabled=true")
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, Api.class })
@ActiveProfiles("test")
public @interface ApiTest {
}
