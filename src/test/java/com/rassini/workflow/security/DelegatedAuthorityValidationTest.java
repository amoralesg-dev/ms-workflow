package com.rassini.workflow.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DelegatedAuthorityValidationTest {

    @SuppressWarnings("unchecked")
    private DelegateIdentityValidationService buildService(IamUserLookupPort port) {
        ObjectProvider<IamUserLookupPort> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(port);
        return new DelegateIdentityValidationService(provider);
    }

    @Test
    void supervisorWithoutManagerRole_shouldBeEligibleForDelegation() {
        IamUserLookupPort port = mock(IamUserLookupPort.class);
        when(port.findByUsername("supervisor_ops")).thenReturn(Optional.of(
                new IamUserLookupPort.IamUserSnapshot("supervisor_ops", true, Set.of("USER_SELF"), "sup@rassini.com")));
        DelegateIdentityValidationService svc = buildService(port);

        assertThatCode(() -> svc.assertEligibleDelegatedTarget("supervisor_ops", "s2_solicitante", true))
                .doesNotThrowAnyException();
    }

    @Test
    void disabledUserInIam_shouldBeRejected() {
        IamUserLookupPort port = mock(IamUserLookupPort.class);
        when(port.findByUsername("supervisor_disabled")).thenReturn(Optional.of(
                new IamUserLookupPort.IamUserSnapshot("supervisor_disabled", false, Set.of("USER_SELF"), "dis@rassini.com")));
        DelegateIdentityValidationService svc = buildService(port);

        assertThatThrownBy(() -> svc.assertEligibleDelegatedTarget("supervisor_disabled", "s2_solicitante", true))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("deshabilitado");
    }

    @Test
    void sodConflict_requestedByCannotBeDelegatedTarget() {
        IamUserLookupPort port = mock(IamUserLookupPort.class);
        DelegateIdentityValidationService svc = buildService(port);

        assertThatThrownBy(() -> svc.assertEligibleDelegatedTarget("s2_solicitante", "s2_solicitante", true))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Segregación de funciones");
    }

    @Test
    void titularLosesAuthority_shouldBlockDelegatedExecution() {
        IamUserLookupPort port = mock(IamUserLookupPort.class);
        when(port.findByUsername("gerente_sin_rol")).thenReturn(Optional.of(
                new IamUserLookupPort.IamUserSnapshot("gerente_sin_rol", true, Set.of("USER_SELF"), "ger@rassini.com")));
        DelegateIdentityValidationService svc = buildService(port);

        assertThatThrownBy(() -> svc.assertTitularStillAuthorized("gerente_sin_rol", List.of("POLIZA_EV_AUT_JEFE_CC")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("ya no cuenta con autoridad vigente");
    }

    @Test
    void titularWithActiveAuthority_shouldAllowDelegatedExecution() {
        IamUserLookupPort port = mock(IamUserLookupPort.class);
        when(port.findByUsername("s2_autorizador_cc")).thenReturn(Optional.of(
                new IamUserLookupPort.IamUserSnapshot("s2_autorizador_cc", true, Set.of("POLIZA_EV_AUT_JEFE_CC"), "aut@rassini.com")));
        DelegateIdentityValidationService svc = buildService(port);

        assertThatCode(() -> svc.assertTitularStillAuthorized("s2_autorizador_cc", List.of("POLIZA_EV_AUT_JEFE_CC")))
                .doesNotThrowAnyException();
    }
}
