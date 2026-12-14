package com.rassini.workflow.security;

import com.rassini.workflow.entity.WorkflowAppRegistry;
import com.rassini.workflow.entity.WorkflowInstanceLink;
import com.rassini.workflow.repository.WorkflowAppRegistryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Servicio centralizado de autorización de recursos y aislamiento multi-aplicación (S02-04).
 * Evalúa la identidad confiable desde SecurityContextHolder (JWT de IAM o S2S autorizado)
 * contra los metadatos registrados en workflow_app_registry sin reglas hardcodeadas por aplicación.
 */
@Service
@RequiredArgsConstructor
public class WorkflowResourceAuthorizationService {

    private final WorkflowAppRegistryRepository appRegistryRepository;

    public Authentication getCurrentAuthentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    public boolean isInternalService(Authentication auth) {
        if (auth == null) {
            return false;
        }
        Set<String> authorities = extractAuthorities(auth);
        return authorities.contains("WORKFLOW_SERVICE_INTERNAL") || authorities.contains("ROLE_SERVICE");
    }

    public boolean isCorporateWorkflowAdmin(Authentication auth) {
        if (auth == null) {
            return false;
        }
        Set<String> authorities = extractAuthorities(auth);
        return authorities.contains("WORKFLOW_ADMIN") || authorities.contains("ROLE_WORKFLOW_ADMIN");
    }

    public boolean hasApplicationAccess(Authentication auth, WorkflowAppRegistry app) {
        if (auth == null || app == null || !Boolean.TRUE.equals(app.getActive())) {
            return false;
        }
        if (isCorporateWorkflowAdmin(auth)) {
            return true;
        }
        if (isInternalService(auth)) {
            // Si el token S2S es un JWT con azp/client_id, validar contra service_client_id si está configurado
            if (auth instanceof JwtAuthenticationToken jwtAuth && app.getServiceClientId() != null && !app.getServiceClientId().isBlank()) {
                Jwt jwt = jwtAuth.getToken();
                String clientId = jwt.getClaimAsString("azp");
                if (clientId == null || clientId.isBlank()) {
                    clientId = jwt.getClaimAsString("client_id");
                }
                if (clientId != null && !clientId.isBlank()) {
                    return app.getServiceClientId().equalsIgnoreCase(clientId.trim());
                }
            }
            return true;
        }

        String prefix = app.getPermissionPrefix();
        if (prefix == null || prefix.isBlank()) {
            return false;
        }
        String normalizedPrefix = prefix.trim().toUpperCase();
        String rolePrefixed = "ROLE_" + normalizedPrefix;

        return extractAuthorities(auth).stream()
                .anyMatch(a -> a.toUpperCase().startsWith(normalizedPrefix) || a.toUpperCase().startsWith(rolePrefixed));
    }

    public void assertCanAccessApplication(WorkflowAppRegistry app) {
        Authentication auth = getCurrentAuthentication();
        if (auth == null) {
            return;
        }
        if (!hasApplicationAccess(auth, app)) {
            throw new AccessDeniedException("Acceso denegado para la aplicación solicitada");
        }
    }

    public void assertCanReadInstance(WorkflowInstanceLink link) {
        Authentication auth = getCurrentAuthentication();
        if (auth == null) {
            return;
        }
        WorkflowAppRegistry app = appRegistryRepository.findByApplicationCodeAndActiveTrue(link.getApplicationCode())
                .orElse(null);

        if (app != null && hasApplicationAccess(auth, app)) {
            return;
        }
        throw new AccessDeniedException("Acceso denegado a la instancia de workflow solicitada");
    }

    public void assertCanReadTask(WorkflowInstanceLink link,
                                  String taskAssignee,
                                  List<String> candidateGroups,
                                  boolean userMatchesTaskAccess) {
        Authentication auth = getCurrentAuthentication();
        if (auth == null) {
            return;
        }
        assertCanReadInstance(link);

        if (isInternalService(auth) || isCorporateWorkflowAdmin(auth)) {
            return;
        }
        if (userMatchesTaskAccess) {
            return;
        }
        if (taskAssignee != null && taskAssignee.equalsIgnoreCase(auth.getName())) {
            return;
        }
        throw new AccessDeniedException("Acceso denegado a la tarea solicitada");
    }

    public Set<String> resolveAuthorizedProcessKeysForCurrentUser() {
        Authentication auth = getCurrentAuthentication();
        if (auth == null || isInternalService(auth) || isCorporateWorkflowAdmin(auth)) {
            return null; // sin restricción adicional por aplicación
        }
        return appRegistryRepository.findAll().stream()
                .filter(app -> Boolean.TRUE.equals(app.getActive()) && hasApplicationAccess(auth, app))
                .flatMap(app -> {
                    String raw = app.getAllowedProcessKeys();
                    if (raw == null || raw.isBlank()) {
                        return java.util.stream.Stream.empty();
                    }
                    return java.util.Arrays.stream(raw.split(","))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty());
                })
                .collect(Collectors.toSet());
    }

    private Set<String> extractAuthorities(Authentication auth) {
        Collection<? extends GrantedAuthority> granted = auth.getAuthorities();
        if (granted == null) {
            return Set.of();
        }
        return granted.stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }
}
