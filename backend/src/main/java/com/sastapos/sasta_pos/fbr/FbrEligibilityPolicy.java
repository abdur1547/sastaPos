package com.sastapos.sasta_pos.fbr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sastapos.sasta_pos.store.Store;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Evaluates authoritative FBR reporting eligibility and canonical document state.
 * Implements UC 14b and Section 6.1/6.2 of the FBR integration plan.
 */
@Component
@Slf4j
public class FbrEligibilityPolicy {

    private final ObjectMapper objectMapper = new ObjectMapper();

    public record EvaluationResult(
            FbrEligibility eligibility,
            FbrDocumentState state,
            String reason) {
    }

    public EvaluationResult evaluate(final Store store, final Map<String, Object> intentValues) {
        // 1. Only stores that completed FBR activation report at all. Registration is permanent,
        //    so the server's current value is authoritative even for late offline uploads.
        if (!Boolean.TRUE.equals(store.getFbrRegistered())) {
            return new EvaluationResult(
                    FbrEligibility.NOT_REGISTERED,
                    FbrDocumentState.NOT_REGISTERED,
                    "Store is not registered with FBR");
        }

        // 2. Live reporting as snapshotted at checkout. A sale made while reporting was paused is
        //    recorded but never sent.
        if (!isTrue(intentValues.get("reporting_enabled"))) {
            return new EvaluationResult(
                    FbrEligibility.REPORTING_OFF,
                    FbrDocumentState.REPORTING_OFF,
                    "FBR reporting was paused when this sale was made");
        }

        final Object taxpayer = intentValues.get("taxpayer_identity");
        if (taxpayer == null || taxpayer.toString().isBlank()) {
            return new EvaluationResult(
                    FbrEligibility.REPORTABLE,
                    FbrDocumentState.NEEDS_ATTENTION,
                    "Store NTN/CNIC is missing");
        }

        // 3. Inspect source snapshot for missing essential fiscal metadata
        final String snapshotJson = (String) intentValues.get("source_snapshot_json");
        if (snapshotJson == null || snapshotJson.isBlank()) {
            return new EvaluationResult(
                    FbrEligibility.REPORTABLE,
                    FbrDocumentState.NEEDS_ATTENTION,
                    "Missing source snapshot data");
        }

        try {
            final JsonNode root = objectMapper.readTree(snapshotJson);
            final Object rawVersion = intentValues.get("snapshot_schema_version");
            final int schemaVersion = rawVersion instanceof Number n ? n.intValue() : 1;

            // Buyer validation: if buyer is registered, NTN/CNIC and address are required
            final JsonNode buyer = root.get("buyer");
            if (buyer != null) {
                final String regType = buyer.has("registrationType") ? buyer.get("registrationType").asText() : "";
                final String ntnCnic = buyer.has("ntnCnic") && !buyer.get("ntnCnic").isNull()
                        ? buyer.get("ntnCnic").asText() : null;
                if ("REGISTERED".equalsIgnoreCase(regType) && (ntnCnic == null || ntnCnic.isBlank())) {
                    return new EvaluationResult(
                            FbrEligibility.REPORTABLE,
                            FbrDocumentState.NEEDS_ATTENTION,
                            "Registered buyer requires valid NTN/CNIC");
                }
            }

            // Item validation: check for line items and pctCode
            final JsonNode items = root.get("items");
            if (items == null || !items.isArray() || items.isEmpty()) {
                return new EvaluationResult(
                        FbrEligibility.REPORTABLE,
                        FbrDocumentState.NEEDS_ATTENTION,
                        "Sale has no items");
            }

            for (final JsonNode item : items) {
                final String pctCode = item.has("pctCode") && !item.get("pctCode").isNull()
                        ? item.get("pctCode").asText() : null;
                final String productName = item.has("productName") ? item.get("productName").asText() : "unknown";
                if (pctCode == null || pctCode.isBlank()) {
                    return new EvaluationResult(
                            FbrEligibility.REPORTABLE,
                            FbrDocumentState.NEEDS_ATTENTION,
                            "Item '" + productName + "' is missing statutory HS/PCT classification code");
                }
                if (schemaVersion >= 2) {
                    final String uom = item.has("uoM") && !item.get("uoM").isNull() ? item.get("uoM").asText() : null;
                    if (uom == null || uom.isBlank()) {
                        return new EvaluationResult(
                                FbrEligibility.REPORTABLE,
                                FbrDocumentState.NEEDS_ATTENTION,
                                "Item '" + productName + "' has a unit of measure with no FBR unit mapping");
                    }
                    if (!item.has("salesTaxAmount") || item.get("salesTaxAmount").isNull()) {
                        return new EvaluationResult(
                                FbrEligibility.REPORTABLE,
                                FbrDocumentState.NEEDS_ATTENTION,
                                "Item '" + productName + "' is missing its sales tax amount");
                    }
                }
            }

        } catch (final Exception e) {
            log.warn("Error parsing source snapshot during eligibility check: {}", e.getMessage());
            return new EvaluationResult(
                    FbrEligibility.REPORTABLE,
                    FbrDocumentState.NEEDS_ATTENTION,
                    "Invalid snapshot JSON payload: " + e.getMessage());
        }

        // 4. Fully compliant and reportable
        return new EvaluationResult(
                FbrEligibility.REPORTABLE,
                FbrDocumentState.READY,
                "Ready for fiscal submission");
    }

    private static boolean isTrue(final Object raw) {
        if (raw instanceof Boolean bool) {
            return bool;
        }
        if (raw == null) {
            return false;
        }
        final String text = raw.toString().trim();
        return "1".equals(text) || "true".equalsIgnoreCase(text);
    }

}
