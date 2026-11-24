package lk.drivehub;

import org.springframework.boot.SpringApplication;

public class TestDrivehubApiApplication {

	public static void main(String[] args) {
		SpringApplication.from(DrivehubApiApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
