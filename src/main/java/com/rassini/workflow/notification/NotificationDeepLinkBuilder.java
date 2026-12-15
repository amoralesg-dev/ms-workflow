package com.rassini.workflow.notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Genera enlaces directos seguros hacia la bandeja corporativa del Portal de Empleados.
 * Nunca incluye tokens, secretos ni credenciales en la URL.
 */
@Component
public class NotificationDeepLinkBuilder {

    @Value("${app.workflow.notifications.portal-base-url:http://localhost:4200/employee-portal}")
    private String portalBaseUrl;

    @Value("${app.workflow.notifications.approvals-path:/workflows/mis-aprobaciones}")
    private String approvalsPath;

    public String buildTaskUrl(String applicationCode, String processInstanceId, String taskId) {
        String base = portalBaseUrl != null ? portalBaseUrl.replaceAll("/+$", "") : "";
        String path = approvalsPath != null && !approvalsPath.isBlank()
                ? (approvalsPath.startsWith("/") ? approvalsPath : "/" + approvalsPath)
                : "/workflows/mis-aprobaciones";
        StringBuilder url = new StringBuilder(base).append(path);
        boolean hasQuery = false;
        if (applicationCode != null && !applicationCode.isBlank()) {
            url.append("?app=").append(encode(applicationCode));
            hasQuery = true;
        }
        if (taskId != null && !taskId.isBlank()) {
            url.append(hasQuery ? "&" : "?").append("taskId=").append(encode(taskId));
            hasQuery = true;
        }
        if (processInstanceId != null && !processInstanceId.isBlank()) {
            url.append(hasQuery ? "&" : "?").append("instanceId=").append(encode(processInstanceId));
        }
        return url.toString();
    }

    private String encode(String value) {
        return URLEncoder.encode(value.trim(), StandardCharsets.UTF_8);
    }
}
