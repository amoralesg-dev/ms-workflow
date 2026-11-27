package com.rassini.workflow.security;

import com.rassini.workflow.config.AppSecurityProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * Filtro de autenticación entre microservicios cuando no hay un token Bearer JWT o para llamadas S2S
 * autorizadas mediante X-Service-Api-Key + cabeceras de contexto verificadas.
 */
@Component
@RequiredArgsConstructor
public class ServiceApiKeyAuthenticationFilter extends OncePerRequestFilter {

    public static final String SERVICE_API_KEY_HEADER = "X-Service-Api-Key";
    public static final String ACTING_USER_HEADER = "X-Acting-User";
    public static final String ACTING_ROLES_HEADER = "X-Acting-Roles";
    public static final String ACTING_CC_HEADER = "X-Cost-Center";

    private final AppSecurityProperties securityProperties;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");
        String apiKey = request.getHeader(SERVICE_API_KEY_HEADER);

        if ((authHeader == null || !authHeader.startsWith("Bearer "))
                && apiKey != null && !apiKey.isBlank()
                && SecurityContextHolder.getContext().getAuthentication() == null) {

            String expectedKey = securityProperties.getServiceApiKey();
            if (expectedKey != null && MessageDigest.isEqual(
                    expectedKey.getBytes(StandardCharsets.UTF_8),
                    apiKey.getBytes(StandardCharsets.UTF_8))) {

                // No confiar en headers X-Acting-User, X-Acting-Roles ni X-Cost-Center para escalación de privilegios.
                // La identidad técnica se fija exclusivamente a SYSTEM_SERVICE con rol técnico ROLE_SERVICE.
                List<SimpleGrantedAuthority> authorities = List.of(
                        new SimpleGrantedAuthority("ROLE_SERVICE"),
                        new SimpleGrantedAuthority("WORKFLOW_SERVICE_INTERNAL")
                );

                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken("SYSTEM_SERVICE", null, authorities);
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }
        filterChain.doFilter(request, response);
    }
}
