package com.rassini.workflow.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Contrato genérico para validar elegibilidad de un usuario delegado o reasignado
 * contra los grupos candidatos de la tarea y las autoridades provenientes de IAM.
 * Cuando existe un IamUserLookupPort activo, ignora autoridades enviadas por cliente
 * y valida existencia, estado habilitado y permisos efectivos directamente contra IAM.
 */
@Service
public class DelegateIdentityValidationService {

    private final ObjectProvider<IamUserLookupPort> iamUserLookupProvider;

    public DelegateIdentityValidationService(ObjectProvider<IamUserLookupPort> iamUserLookupProvider) {
        this.iamUserLookupProvider = iamUserLookupProvider;
    }

    public void assertActiveIamUser(String username) {
        if (username == null || username.isBlank() || "anonymousUser".equalsIgnoreCase(username.trim())) {
            throw new AccessDeniedException("Usuario inválido o no autenticado");
        }
        IamUserLookupPort iamPort = iamUserLookupProvider.getIfAvailable();
        if (iamPort != null) {
            IamUserLookupPort.IamUserSnapshot snapshot;
            try {
                snapshot = iamPort.findByUsername(username.trim())
                        .orElseThrow(() -> new AccessDeniedException("El usuario '" + username + "' no existe en IAM"));
            } catch (AccessDeniedException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new AccessDeniedException(
                        "No fue posible validar al usuario '" + username + "' contra IAM (denegación segura)", ex);
            }
            if (!snapshot.enabled()) {
                throw new AccessDeniedException("El usuario '" + username + "' está deshabilitado en IAM");
            }
        }
    }

    public void assertTitularStillAuthorized(String titularUsername, List<String> candidateGroups) {
        assertActiveIamUser(titularUsername);
        IamUserLookupPort iamPort = iamUserLookupProvider.getIfAvailable();
        if (iamPort == null || candidateGroups == null || candidateGroups.isEmpty()) {
            return;
        }
        IamUserLookupPort.IamUserSnapshot snapshot = iamPort.findByUsername(titularUsername.trim())
                .orElseThrow(() -> new AccessDeniedException("El titular '" + titularUsername + "' no existe en IAM"));
        Set<String> normTitular = snapshot.authorities().stream()
                .filter(a -> a != null && !a.isBlank())
                .map(a -> {
                    String c = a.trim().toUpperCase();
                    return c.startsWith("ROLE_") ? c : "ROLE_" + c;
                })
                .collect(Collectors.toSet());
        boolean matchesAnyGroup = candidateGroups.stream()
                .filter(g -> g != null && !g.isBlank())
                .map(g -> {
                    String c = g.trim().toUpperCase();
                    return c.startsWith("ROLE_") ? c : "ROLE_" + c;
                })
                .anyMatch(normTitular::contains);
        if (!matchesAnyGroup) {
            throw new AccessDeniedException(
                    "El titular '" + titularUsername + "' ya no cuenta con autoridad vigente para la tarea delegada");
        }
    }

    public void assertEligibleDelegatedTarget(String targetUsername, String requestedBy, boolean isApprovalTask) {
        if (targetUsername == null || targetUsername.isBlank()
                || "anonymousUser".equalsIgnoreCase(targetUsername.trim())) {
            throw new AccessDeniedException("El usuario destino de la delegación no es válido");
        }
        if (isApprovalTask && requestedBy != null && targetUsername.trim().equalsIgnoreCase(requestedBy.trim())) {
            throw new AccessDeniedException(
                    "Segregación de funciones: no se puede delegar una tarea de aprobación al solicitante original");
        }
        assertActiveIamUser(targetUsername);
    }

    public void assertEligibleTargetUser(String targetUsername,
                                         String requestedBy,
                                         boolean isApprovalTask,
                                         List<String> candidateGroups,
                                         Collection<String> fallbackAuthorities) {
        if (targetUsername == null || targetUsername.isBlank()
                || "anonymousUser".equalsIgnoreCase(targetUsername.trim())) {
            throw new AccessDeniedException("El usuario destino de la delegación/reasignación no es válido");
        }
        if (isApprovalTask && requestedBy != null && targetUsername.trim().equalsIgnoreCase(requestedBy.trim())) {
            throw new AccessDeniedException(
                    "Segregación de funciones: no se puede delegar ni reasignar una tarea de aprobación al solicitante original");
        }

        Collection<String> effectiveAuthorities = fallbackAuthorities;
        IamUserLookupPort iamPort = iamUserLookupProvider.getIfAvailable();
        if (iamPort != null) {
            IamUserLookupPort.IamUserSnapshot snapshot;
            try {
                snapshot = iamPort.findByUsername(targetUsername.trim())
                        .orElseThrow(() -> new AccessDeniedException("El usuario destino '" + targetUsername + "' no existe en IAM"));
            } catch (AccessDeniedException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new AccessDeniedException(
                        "No fue posible validar al usuario '" + targetUsername + "' contra IAM (denegación segura)", ex);
            }
            if (!snapshot.enabled()) {
                throw new AccessDeniedException("El usuario destino '" + targetUsername + "' está deshabilitado en IAM");
            }
            effectiveAuthorities = snapshot.authorities();
        }

        if (candidateGroups != null && !candidateGroups.isEmpty() && effectiveAuthorities != null) {
            Set<String> normTarget = effectiveAuthorities.stream()
                    .filter(a -> a != null && !a.isBlank())
                    .map(a -> {
                        String c = a.trim().toUpperCase();
                        return c.startsWith("ROLE_") ? c : "ROLE_" + c;
                    })
                    .collect(Collectors.toSet());

            boolean matchesAnyGroup = candidateGroups.stream()
                    .filter(g -> g != null && !g.isBlank())
                    .map(g -> {
                        String c = g.trim().toUpperCase();
                        return c.startsWith("ROLE_") ? c : "ROLE_" + c;
                    })
                    .anyMatch(normTarget::contains);

            if (!matchesAnyGroup) {
                throw new AccessDeniedException(
                        "El usuario destino '" + targetUsername + "' no cuenta con permisos IAM compatibles con los grupos candidatos de la tarea");
            }
        }
    }
}
