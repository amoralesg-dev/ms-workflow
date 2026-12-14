package com.rassini.workflow.security;

import com.rassini.workflow.config.AppSecurityProperties;
import com.rassini.workflow.repository.WorkflowAppRegistryRepository;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class CustomJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private static final String WORKFLOW_INVOKE_SCOPE = "workflow.invoke";

    private final AppSecurityProperties securityProperties;
    private final WorkflowAppRegistryRepository appRegistryRepository;

    public CustomJwtAuthenticationConverter(AppSecurityProperties securityProperties,
                                            WorkflowAppRegistryRepository appRegistryRepository) {
        this.securityProperties = securityProperties;
        this.appRegistryRepository = appRegistryRepository;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Set<String> roleValues = new LinkedHashSet<>();
        roleValues.addAll(extractClaimValues(jwt.getClaim("roles")));
        roleValues.addAll(extractClaimValues(jwt.getClaim("authorities")));

        Collection<GrantedAuthority> authorities = roleValues.stream()
                .map(this::normalizeRole)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Set<String> permissions = extractClaimValues(jwt.getClaim("permissions"));
        for (String permission : permissions) {
            authorities.add(new SimpleGrantedAuthority(permission.trim().toUpperCase()));
        }

        // Extraer scopes OAuth2 (claims "scope" y "scp", como String separado por espacios o Collection)
        Set<String> scopes = new LinkedHashSet<>();
        scopes.addAll(extractScopeValues(jwt.getClaim("scope")));
        scopes.addAll(extractScopeValues(jwt.getClaim("scp")));
        for (String scope : scopes) {
            authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope));
        }

        // Otorgar WORKFLOW_SERVICE_INTERNAL únicamente si concurren:
        // 1) scope "workflow.invoke"
        // 2) identidad de cliente técnico autorizada en workflow_app_registry (azp / client_id, o sub en client_credentials sin roles/permisos humanos)
        if (scopes.contains(WORKFLOW_INVOKE_SCOPE)) {
            String clientId = resolveTechnicalClientId(jwt, roleValues.isEmpty() && permissions.isEmpty());
            if (clientId != null && appRegistryRepository.existsByServiceClientIdIgnoreCaseAndActiveTrue(clientId)) {
                authorities.add(new SimpleGrantedAuthority("WORKFLOW_SERVICE_INTERNAL"));
                authorities.add(new SimpleGrantedAuthority("ROLE_SERVICE"));
            }
        }

        String costCenter = jwt.getClaimAsString("costCenterCode");
        if (costCenter == null || costCenter.isBlank()) {
            costCenter = jwt.getClaimAsString("bu");
        }
        if (costCenter != null && !costCenter.isBlank()) {
            for (String cc : costCenter.split(",")) {
                if (!cc.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority("CC_" + cc.trim()));
                }
            }
        }

        String principalName = jwt.getSubject() != null ? jwt.getSubject() : "desconocido";
        return new JwtAuthenticationToken(jwt, authorities, principalName);
    }

    private Set<String> extractClaimValues(Object value) {
        if (value == null) {
            return Set.of();
        }
        if (value instanceof String text) {
            return List.of(text.split(",")).stream()
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream()
                    .map(String::valueOf)
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        return Set.of();
    }

    private String resolveTechnicalClientId(Jwt jwt, boolean noHumanClaims) {
        String azp = jwt.getClaimAsString("azp");
        if (azp != null && !azp.isBlank()) {
            return azp.trim();
        }
        String clientId = jwt.getClaimAsString("client_id");
        if (clientId != null && !clientId.isBlank()) {
            return clientId.trim();
        }
        if (noHumanClaims && jwt.getSubject() != null && !jwt.getSubject().isBlank()) {
            return jwt.getSubject().trim();
        }
        return null;
    }

    private Set<String> extractScopeValues(Object value) {
        if (value == null) {
            return Set.of();
        }
        if (value instanceof String scope) {
            if (scope.isBlank()) {
                return Set.of();
            }
            return List.of(scope.split("\\s+")).stream()
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream()
                    .map(String::valueOf)
                    .flatMap(s -> List.of(s.split("\\s+")).stream())
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        return Set.of();
    }

    private String normalizeRole(String role) {
        String cleaned = role.trim();
        if (cleaned.startsWith("ROLE_") || cleaned.startsWith("CC_")) {
            return cleaned;
        }
        return "ROLE_" + cleaned.toUpperCase();
    }
}
