package lk.drivehub;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * DriveHub LK API: a modular monolith. Each direct sub-package of {@code lk.drivehub} is an
 * application module (see {@code package-info.java} in each) and a future service boundary.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class DrivehubApiApplication {

	/**
	 * The JVM runs in UTC so JDBC date/time conversions never shift values (e.g. a TIME 06:00 read
	 * back as 11:30 on a Colombo machine). Business rules use {@code BusinessZone} explicitly.
	 * Tests and {@code spring-boot:run} pass {@code -Duser.timezone=UTC} too (pom.xml).
	 */
	static void useUtc() {
		java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
	}

	public static void main(String[] args) {
		useUtc();
		SpringApplication.run(DrivehubApiApplication.class, args);
	}

}
