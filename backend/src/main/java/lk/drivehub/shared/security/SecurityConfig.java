package lk.drivehub.shared.security;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.StringUtils;

/**
 * Stateless API security. Public: marketplace, auth, meta, docs, health, payment webhooks.
 * Everything else needs a Bearer access token signed by this API (HS256). Fine-grained checks
 * (which school, which student) happen in services through {@link CurrentUser}.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

	@Bean
	SecurityFilterChain api(HttpSecurity http, ProblemAuthHandlers problems, Converter<Jwt, AbstractAuthenticationToken> converter)
			throws Exception {
		http.csrf(c -> c.disable()) // bearer tokens; the refresh cookie is SameSite=Lax and path-scoped
			.cors(Customizer.withDefaults())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(a -> a
				.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
				.requestMatchers("/api/v1/public/**", "/api/v1/meta", "/api/v1/webhooks/**").permitAll()
				.requestMatchers("/api/v1/auth/otp/**", "/api/v1/auth/password", "/api/v1/auth/refresh", "/api/v1/auth/logout",
						"/api/v1/auth/demo-accounts").permitAll()
				.requestMatchers("/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
				// Metrics for Prometheus. Not reachable from outside: the gateway never routes /actuator (k8s/base/40-routes.yaml).
				.requestMatchers("/actuator/prometheus").permitAll()
				.requestMatchers("/error").permitAll()
				// Local dev tools (SMS inbox, run a job now). The controllers only exist when drivehub.dev-tools=true.
				.requestMatchers("/api/v1/dev/**").permitAll()
				.anyRequest().authenticated())
			.oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter))
				.authenticationEntryPoint(problems)
				.accessDeniedHandler(problems))
			.exceptionHandling(e -> e.authenticationEntryPoint(problems).accessDeniedHandler(problems));
		return http.build();
	}

	@Bean
	SecretKey jwtKey(AuthProperties props) {
		if (!StringUtils.hasText(props.jwtSecret()) || props.jwtSecret().getBytes(StandardCharsets.UTF_8).length < 32) {
			throw new IllegalStateException("drivehub.auth.jwt-secret must be set to at least 32 bytes");
		}
		return new SecretKeySpec(props.jwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	@Bean
	JwtEncoder jwtEncoder(SecretKey key) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(key));
	}

	@Bean
	JwtDecoder jwtDecoder(SecretKey key, AuthProperties props) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(props.issuer()));
		return decoder;
	}

	/** Turns the token's claims into a {@link CurrentUser} principal. */
	@Bean
	Converter<Jwt, AbstractAuthenticationToken> currentUserConverter() {
		return jwt -> {
			List<Grant> grants = new ArrayList<>();
			Object raw = jwt.getClaims().get(TokenClaims.GRANTS);
			if (raw instanceof List<?> list) {
				for (Object o : list) {
					if (o instanceof Map<?, ?> m) {
						grants.add(new Grant(Role.valueOf(String.valueOf(m.get("role"))), uuid(m.get("schoolId")),
								uuid(m.get("studentId")), uuid(m.get("instructorId"))));
					}
				}
			}
			var user = new CurrentUser(UUID.fromString(jwt.getSubject()), jwt.getClaimAsString(TokenClaims.NAME), List.copyOf(grants));
			var authorities = grants.stream().map(g -> new SimpleGrantedAuthority("ROLE_" + g.role().name())).distinct().toList();
			return new CurrentUserAuthentication(user, jwt, authorities);
		};
	}

	private static UUID uuid(Object o) {
		return o == null ? null : UUID.fromString(o.toString());
	}
}
