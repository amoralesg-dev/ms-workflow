package com.rassini.workflow.service.impl;

import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Adaptador aislado de compatibilidad hacia atrás para las variables históricas de compuertas
 * del flujo EVALUACION_PROVEEDORES (Sprint 1).
 *
 * <p>NOTA DE ARQUITECTURA (S02-02): El núcleo de ms-workflow inyecta variables estándar genéricas
 * (approved, lastAction, lastTaskKey, lastPerformedBy) para cualquier BPMN. Este adaptador se
 * mantiene exclusivamente para preservar compatibilidad con el XML actual de EVALUACION_PROVEEDORES
 * y deberá retirarse cuando dicho BPMN migre a las variables estándar.</p>
 */
@Component
public class LegacyEvaluacionProveedoresGatewayAdapter {

    public static final String PROCESS_KEY = "EVALUACION_PROVEEDORES";

    public boolean supports(String processDefinitionKey) {
        return PROCESS_KEY.equals(processDefinitionKey);
    }

    public void applyLegacyVariables(String taskDefinitionKey, String action, Map<String, Object> vars) {
        boolean isApproved = "APPROVE".equalsIgnoreCase(action) || "COMPLETE".equalsIgnoreCase(action);

        switch (taskDefinitionKey) {
            case "ut_crea_requisicion" -> {
                if (!vars.containsKey("existeContrato")) {
                    vars.put("existeContrato", false);
                }
            }
            case "ut_selecciona_crea_partida_ppto" -> {
                if (!vars.containsKey("excedePpto")) {
                    vars.put("excedePpto", false);
                }
            }
            case "ut_autorizacion_especial_contrato" -> vars.put("aprobadoEspecialContrato", isApproved);
            case "ut_autorizacion_jefe_cc_contrato" -> vars.put("aprobadoJefeCcContrato", isApproved);
            case "ut_autorizacion_contraloria_contrato" -> vars.put("aprobadoContraloriaContrato", isApproved);
            case "ut_carga_cotizaciones" -> {
                Object countObj = vars.get("cantidadCotizaciones");
                int count = countObj instanceof Number n ? n.intValue() : 0;
                if (!vars.containsKey("existenTresCotizaciones")) {
                    vars.put("existenTresCotizaciones", count >= 3);
                }
            }
            case "ut_selecciona_partida_ppto_cotizacion" -> {
                if (!vars.containsKey("excedeONoExistePpto")) {
                    vars.put("excedeONoExistePpto", false);
                }
            }
            case "ut_autorizacion_especial_cotizacion" -> vars.put("aprobadoEspecialCotizacion", isApproved);
            case "ut_autorizacion_jefe_cc_cotizacion",
                 "ut_autorizacion_contraloria_cotizacion",
                 "ut_autorizacion_direccion_cotizacion" -> vars.put("aprobadoCadenaCotizacion", isApproved);
            default -> {
            }
        }
    }
}
