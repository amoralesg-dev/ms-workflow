-- Script idempotente para registrar el cliente OAuth2 exclusivo de pruebas Postman (LOCAL / DEV)
-- NO ejecutar en PROD sin autorizacion expresa de Seguridad.
-- Mantiene PKCE obligatorio (S256), cliente publico sin secret, y sin modificar poliza-electronica-client.

USE iam;

-- 1. Asegurar que poliza-electronica-client no tenga el callback de Postman
DELETE FROM oauth_client_redirect_uris
WHERE oauth_client_id = (SELECT id FROM oauth_clients WHERE client_id = 'poliza-electronica-client')
  AND uri = 'https://oauth.pstmn.io/v1/callback';

-- 2. Registrar cliente publico exclusivo para pruebas Postman (idempotente)
INSERT INTO oauth_clients (
    client_id,
    client_secret,
    client_name,
    application_id,
    client_authentication_methods,
    authorization_grant_types,
    scopes,
    require_proof_key,
    require_authorization_consent,
    access_token_time_to_live_seconds,
    refresh_token_time_to_live_seconds,
    reuse_refresh_tokens,
    enabled
)
SELECT
    'rassini-postman-test-client',
    NULL,
    'Rassini Postman Test Client (PKCE - No Prod)',
    (SELECT application_id FROM oauth_clients WHERE client_id = 'poliza-electronica-client' LIMIT 1),
    'none',
    'authorization_code,refresh_token',
    'openid,profile,email,roles,permissions',
    1,
    0,
    3600,
    86400,
    0,
    1
WHERE NOT EXISTS (
    SELECT 1 FROM oauth_clients WHERE client_id = 'rassini-postman-test-client'
);

-- 3. Registrar callback URI oficial de Postman (idempotente)
INSERT INTO oauth_client_redirect_uris (oauth_client_id, uri, uri_type)
SELECT c.id, 'https://oauth.pstmn.io/v1/callback', 'REDIRECT'
FROM oauth_clients c
WHERE c.client_id = 'rassini-postman-test-client'
  AND NOT EXISTS (
      SELECT 1 FROM oauth_client_redirect_uris u
      WHERE u.oauth_client_id = c.id AND u.uri = 'https://oauth.pstmn.io/v1/callback'
  );
