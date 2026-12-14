package com.rassini.workflow.security;

import java.util.Optional;
import java.util.Set;

/**
 * Puerto genérico S2S para consultar existencia, estado habilitado y permisos efectivos
 * de un usuario en el IAM corporativo (employee-portal).
 */
public interface IamUserLookupPort {

    Optional<IamUserSnapshot> findByUsername(String username);

    record IamUserSnapshot(String username, boolean enabled, Set<String> authorities, String costCenterCode) {}
}
