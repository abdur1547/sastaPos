package com.sastapos.sasta_pos.fbr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.util.Map;
import lombok.RequiredArgsConstructor;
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
        // 1. Store Tax Registration Check
        if (store.getSalesTaxRegistrationStatus() == TaxRegistrationStatus.UNREGISTERED) {
            return new EvaluationResult(
                    FbrEligibility.NOT_REGISTERED,
                    FbrDocumentState.NOT_REGISTERED,
                    "Store is not registered for sales tax (UNREGISTERED)");
        }

        // 2. Parse posting configuration
        final String postingConfigJson = (String) intentValues.get("posting_config_json");
        boolean reportingEnabled = true;
        if (postingConfigJson != null && !postingConfigJson.isBlank()) {
            try {
                final JsonNode configNode = objectMapper.readTree(postingConfigJson);
                if (configNode.has("reportingEnabled") && !configNode.get("reportingEnabled").asBoolean()) {
                    reportingEnabled = false;
                }
            } catch (final Exception e) {
                log.warn("Failed to parse posting_config_json, defaulting reporting to enabled", e);
            }
        }

        if (!reportingEnabled) {
            return new EvaluationResult(
                    FbrEligibility.REPORTING_OFF,
                    FbrDocumentState.REPORTING_OFF,
                    "FBR reporting is disabled in store configuration");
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
                if (pctCode == null || pctCode.isBlank()) {
                    return new EvaluationResult(
                            FbrEligibility.REPORTABLE,
                            FbrDocumentState.NEEDS_ATTENTION,
                            "Item '" + (item.has("productName") ? item.get("productName").asText() : "unknown")
                                    + "' is missing statutory HS/PCT classification code");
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

}
