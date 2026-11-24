package lk.drivehub.shared.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

	@Bean
	OpenAPI driveHubOpenApi() {
		return new OpenAPI().info(new Info()
			.title("DriveHub LK API")
			.version("v1")
			.description("Backend for the DriveHub LK driving-school platform. Field names match the frontend's src/lib/types.ts."));
	}
}
