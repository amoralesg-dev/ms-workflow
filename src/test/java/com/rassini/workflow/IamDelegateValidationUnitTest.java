package com.rassini.workflow;

import com.rassini.workflow.security.DelegateIdentityValidationService;
import com.rassini.workflow.security.IamUserLookupPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IamDelegateValidationUnitTest {

    @SuppressWarnings("unchecked")
    private DelegateIdentityValidationService serviceWith(IamUserLookupPort port) {
        ObjectProvider<IamUserLookupPort> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(port);
        return new DelegateIdentityValidationService(provider);
    }

    @Test
    void usuarioHabilitadoConPermisoEnIam_esAceptado() {
        IamUserLookupPort port = u -> Optional.of(new IamUserLookupPort.IamUserSnapshot(
                u, true, Set.of("POLIZA_EV_AUT_JEFE_CC", "WORKFLOW_TAREA_COMPLETAR"), null));
        DelegateIdentityValidationService svc = serviceWith(port);

        assertDoesNotThrow(() -> svc.assertEligibleTargetUser(
                "s2_suplente_cc", "s2_solicitante", true, List.of("POLIZA_EV_AUT_JEFE_CC"), Set.of()));
    }

    @Test
    void usuarioDeshabilitadoEnIam_esRechazado() {
        IamUserLookupPort port = u -> Optional.of(new IamUserLookupPort.IamUserSnapshot(
                u, false, Set.of("POLIZA_EV_AUT_JEFE_CC"), null));
        DelegateIdentityValidationService svc = serviceWith(port);

        assertThrows(AccessDeniedException.class, () -> svc.assertEligibleTargetUser(
                "s2_disabled", "s2_solicitante", true, List.of("POLIZA_EV_AUT_JEFE_CC"), Set.of("POLIZA_EV_AUT_JEFE_CC")));
    }

    @Test
    void usuarioInexistenteEnIam_esRechazado() {
        IamUserLookupPort port = u -> Optional.empty();
        DelegateIdentityValidationService svc = serviceWith(port);

        assertThrows(AccessDeniedException.class, () -> svc.assertEligibleTargetUser(
                "no_existe", "s2_solicitante", true, List.of("POLIZA_EV_AUT_JEFE_CC"), Set.of("POLIZA_EV_AUT_JEFE_CC")));
    }

    @Test
    void usuarioSinPermisoEnIam_ignoraPermisosEnviadosPorClienteYRechaza() {
        IamUserLookupPort port = u -> Optional.of(new IamUserLookupPort.IamUserSnapshot(
                u, true, Set.of("POLIZA_EV_COMPRADOR"), null));
        DelegateIdentityValidationService svc = serviceWith(port);

        // Cliente intenta inyectar POLIZA_EV_AUT_JEFE_CC -> debe ignorarse y rechazarse
        assertThrows(AccessDeniedException.class, () -> svc.assertEligibleTargetUser(
                "s2_comprador", "s2_solicitante", true, List.of("POLIZA_EV_AUT_JEFE_CC"), Set.of("POLIZA_EV_AUT_JEFE_CC")));
    }

    @Test
    void falloComunicacionConIam_aplicaFailClosed() {
        IamUserLookupPort port = u -> { throw new RuntimeException("Connection refused"); };
        DelegateIdentityValidationService svc = serviceWith(port);

        assertThrows(AccessDeniedException.class, () -> svc.assertEligibleTargetUser(
                "s2_suplente_cc", "s2_solicitante", true, List.of("POLIZA_EV_AUT_JEFE_CC"), Set.of("POLIZA_EV_AUT_JEFE_CC")));
    }
}
