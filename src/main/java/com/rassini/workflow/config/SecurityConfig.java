package com.rassini.workflow.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rassini.workflow.exception.ApiErrorResponse;
import com.rassini.workflow.security.CorrelationIdFilter;
import com.rassini.workflow.security.CustomJwtAuthenticationConverter;
import com.rassini.workflow.security.ServiceApiKeyAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
@EnableConfigurationProperties(AppSecurityProperties.class)
public class SecurityConfig {

    private final AppSecurityProperties securityProperties;
    private final CustomJwtAuthenticationConverter jwtAuthenticationConverter;
    private final ServiceApiKeyAuthenticationFilter serviceApiKeyAuthenticationFilter;
    private final ObjectMapper objectMapper;

    @Value("#{'${cors.allowed-origins:http://localhost:4200,http://localhost:4206}'.split(',')}")
    private List<String> allowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(serviceApiKeyAuthenticationFilter, BearerTokenAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/api-docs/**",
                                "/actuator/health",
                                "/actuator/info",
                                "/actuator/prometheus")
                        .permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint((request, response, ex) -> {
                            log.warn("Rechazo de seguridad HTTP {} {} {} - {}",
                                    HttpServletResponse.SC_UNAUTHORIZED,
                                    request.getMethod(),
                                    request.getRequestURI(),
                                    "Autenticacion requerida o token invalido");
                            writeSecurityError(request.getRequestURI(), response, HttpServletResponse.SC_UNAUTHORIZED, "No autenticado", "Token invalido o expirado");
                        })
                        .jwt(jwt -> jwt
                                .decoder(jwtDecoder())
                                .jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .exceptionHandling(handler -> handler
                        .authenticationEntryPoint((request, response, ex) -> {
                            log.warn("Rechazo de seguridad HTTP {} {} {} - {}",
                                    HttpServletResponse.SC_UNAUTHORIZED,
                                    request.getMethod(),
                                    request.getRequestURI(),
                                    "Autenticacion requerida o token invalido");
                            writeSecurityError(request.getRequestURI(), response, HttpServletResponse.SC_UNAUTHORIZED, "No autenticado", ex.getMessage());
                        })
                        .accessDeniedHandler((request, response, ex) -> {
                            log.warn("Rechazo de seguridad HTTP {} {} {} - {}",
                                    HttpServletResponse.SC_FORBIDDEN,
                                    request.getMethod(),
                                    request.getRequestURI(),
                                    "Permisos insuficientes");
                            writeSecurityError(request.getRequestURI(), response, HttpServletResponse.SC_FORBIDDEN, "Acceso denegado", ex.getMessage());
                        }));

        return http.build();
    }

    @org.springframework.beans.factory.annotation.Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri:}")
    private String jwkSetUri;

    @org.springframework.beans.factory.annotation.Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}")
    private String issuerUri;

    @org.springframework.beans.factory.annotation.Value("${spring.security.oauth2.resourceserver.jwt.audiences:}")
    private String expectedAudience;

    private final org.springframework.core.env.Environment environment;

    @Bean
    public JwtDecoder jwtDecoder() {
        if (jwkSetUri != null && !jwkSetUri.isBlank()) {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
            java.util.List<OAuth2TokenValidator<Jwt>> validators = new java.util.ArrayList<>();
            validators.add(JwtValidators.createDefault());
            if (issuerUri != null && !issuerUri.isBlank()) {
                validators.add(JwtValidators.createDefaultWithIssuer(issuerUri));
            }
            if (expectedAudience != null && !expectedAudience.isBlank()) {
                validators.add(new org.springframework.security.oauth2.jwt.JwtClaimValidator<java.util.List<String>>(
                        "aud", aud -> aud != null && aud.contains(expectedAudience)));
            }
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
            return decoder;
        }
        if (!environment.acceptsProfiles(org.springframework.core.env.Profiles.of("test"))) {
            throw new IllegalStateException("spring.security.oauth2.resourceserver.jwt.jwk-set-uri es obligatorio fuera del perfil test");
        }
        try {
            java.security.KeyPairGenerator kpg = java.security.KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048);
            java.security.interfaces.RSAPublicKey testPublicKey = (java.security.interfaces.RSAPublicKey) kpg.generateKeyPair().getPublic();
            return NimbusJwtDecoder.withPublicKey(testPublicKey).build();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("No se pudo inicializar RSA para pruebas", e);
        }
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(allowedOrigins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Authorization", CorrelationIdFilter.CORRELATION_ID_HEADER));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    private void writeSecurityError(String path, HttpServletResponse response, int status, String error, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiErrorResponse body = ApiErrorResponse.builder()
                .timestamp(LocalDateTime.now())
                .status(status)
                .error(error)
                .message(message)
                .path(path)
                .correlationId(MDC.get(CorrelationIdFilter.MDC_KEY))
                .details(List.of())
                .build();
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
