package com.rassini.workflow.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "app.security")
public class AppSecurityProperties {
    private JwtProperties jwt = new JwtProperties();
    private String serviceApiKey = "RASSINI_WORKFLOW_INTERNAL_KEY_2026";

    @Data
    public static class JwtProperties {
        private String secret = "CHANGE_ME_DEV_SECRET_CHANGE_ME_DEV_SECRET_123456789";
        private String issuer = "";
        private String audience = "";
        private String defaultRole = "ROLE_SOLICITANTE";
    }
}
