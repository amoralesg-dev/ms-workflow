package com.rassini.workflow.security;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Adaptador HTTP S2S hacia employee-portal (IAM) usando exclusivamente OAuth2 client_credentials
 * (nunca reenvía el JWT de un usuario humano sin permiso de consulta al directorio).
 * Aplica comportamiento fail-closed ante cualquier error de autenticación o comunicación.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.workflow.iam.lookup-enabled", havingValue = "true")
public class IamHttpUserLookupAdapter implements IamUserLookupPort {

    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${app.workflow.iam.base-url:http://localhost:8083/employee-portal}")
    private String iamBaseUrl;

    @Value("${app.workflow.iam.token-url:http://localhost:8083/employee-portal/oauth2/token}")
    private String tokenUrl;

    @Value("${app.workflow.iam.client-id:}")
    private String clientId;

    @Value("${app.workflow.iam.client-secret:}")
    private String clientSecret;

    @Value("${app.workflow.iam.scope:users.read}")
    private String scope;

    private volatile String cachedToken;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;

    @Override
    public Optional<IamUserSnapshot> findByUsername(String username) {
        String s2sToken = obtainServiceToken();
        String url = iamBaseUrl + "/api/v1/users/by-username/" + username + "/access-summary";

        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        headers.setBearerAuth(s2sToken);

        try {
            ResponseEntity<JsonNode> resp = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
            JsonNode body = resp.getBody();
            JsonNode data = body != null && body.has("data") ? body.get("data") : body;
            if (data == null || data.isNull()) {
                return Optional.empty();
            }
            boolean enabled = data.path("enabled").asBoolean(false);
            Set<String> authorities = new LinkedHashSet<>();
            JsonNode authNode = data.path("authorities");
            if (authNode.isArray()) {
                authNode.forEach(n -> authorities.add(n.asText()));
            }
            return Optional.of(new IamUserSnapshot(username, enabled, authorities, null));
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("Error consultando IAM S2S para usuario '{}': {}", username, ex.getMessage());
            throw new AccessDeniedException("Error de comunicación con IAM al validar delegado (fail-closed)", ex);
        }
    }

    private synchronized String obtainServiceToken() {
        if (cachedToken != null && Instant.now().isBefore(tokenExpiresAt.minusSeconds(30))) {
            return cachedToken;
        }
        if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
            throw new AccessDeniedException("Credenciales S2S (app.workflow.iam.client-id/client-secret) no configuradas (fail-closed)");
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            headers.setBasicAuth(clientId, clientSecret);

            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("scope", scope);

            ResponseEntity<JsonNode> resp = restTemplate.exchange(
                    tokenUrl, HttpMethod.POST, new HttpEntity<>(form, headers), JsonNode.class);
            JsonNode body = resp.getBody();
            String token = body != null ? body.path("access_token").asText(null) : null;
            long expiresIn = body != null ? body.path("expires_in").asLong(300) : 300;
            if (token == null || token.isBlank()) {
                throw new AccessDeniedException("IAM no devolvió access_token S2S válido (fail-closed)");
            }
            this.cachedToken = token;
            this.tokenExpiresAt = Instant.now().plusSeconds(expiresIn);
            return token;
        } catch (AccessDeniedException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Error obteniendo token S2S client_credentials desde IAM: {}", ex.getMessage());
            throw new AccessDeniedException("No fue posible autenticar ms-workflow contra IAM S2S (fail-closed)", ex);
        }
    }
}
