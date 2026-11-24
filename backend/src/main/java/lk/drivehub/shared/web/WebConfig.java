package lk.drivehub.shared.web;

import lk.drivehub.shared.config.DriveHubProperties;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Every {@code @RestController} in {@code lk.drivehub} is served under {@code /api/v1}, so
 * controllers declare only their own path (e.g. {@code /public/schools}).
 */
@Configuration(proxyBeanMethods = false)
class WebConfig implements WebMvcConfigurer {

	private final DriveHubProperties props;

	WebConfig(DriveHubProperties props) {
		this.props = props;
	}

	@Override
	public void configurePathMatch(PathMatchConfigurer configurer) {
		configurer.addPathPrefix(props.api().basePath(),
				HandlerTypePredicate.forBasePackage("lk.drivehub").and(HandlerTypePredicate.forAnnotation(RestController.class)));
	}

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		var origins = props.cors().allowedOrigins();
		if (origins.isEmpty()) {
			return;
		}
		registry.addMapping(props.api().basePath() + "/**")
			.allowedOrigins(origins.toArray(String[]::new))
			.allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
			.allowedHeaders("*")
			.exposedHeaders(RequestIdFilter.HEADER, "Content-Disposition", "Retry-After")
			.allowCredentials(true)
			.maxAge(3600);
	}
}
