package com.sastapos.sasta_pos.fbr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Strict response mapper for FBR DI v1.12 wire responses.
 * Implements UC 14c and Section 7 of the FBR integration plan.
 */
@Component
@Slf4j
public class FbrResponseMapper {

    private final ObjectMapper objectMapper = new ObjectMapper();

    public record MappedResponse(
            FbrDocumentState outcome,
            String fbrInvoiceId,
            String fbrDatedRaw,
            String validationStatusCode,
            String validationStatus,
            String actionableErrorMessage,
            String transportCertainty,
            String normalizedErrorsJson,
            String itemResultsJson
    ) {
    }

    public MappedResponse mapResponse(final int httpStatus, final String responseBodyText, final int expectedItemCount) {
        // Transport level non-200 responses
        if (httpStatus != 200) {
            log.warn("Non-200 HTTP response from FBR: {}", httpStatus);
            String errorMsg = "HTTP " + httpStatus;
            try {
                if (responseBodyText != null && !responseBodyText.isBlank()) {
                    final JsonNode errNode = objectMapper.readTree(responseBodyText);
                    if (errNode.has("message")) {
                        errorMsg += ": " + errNode.get("message").asText();
                    } else if (errNode.has("error")) {
                        errorMsg += ": " + errNode.get("error").asText();
                    }
                }
            } catch (final Exception ignored) {
            }

            // HTTP 5xx or server crash -> OUTCOME_UNKNOWN (cannot assume non-delivery)
            // HTTP 401/403 -> REJECTED (unauthorized credentials, proven pre-processing refusal)
            if (httpStatus == 401 || httpStatus == 403) {
                return new MappedResponse(
                        FbrDocumentState.REJECTED,
                        null,
                        null,
                        String.valueOf(httpStatus),
                        "Unauthorized",
                        "FBR credential authorization rejected (" + errorMsg + ")",
                        "RESPONSE_RECEIVED",
                        null,
                        null
                );
            }

            return new MappedResponse(
                    FbrDocumentState.OUTCOME_UNKNOWN,
                    null,
                    null,
                    String.valueOf(httpStatus),
                    "HttpError",
                    "FBR gateway error: " + errorMsg,
                    "DELIVERY_UNKNOWN",
                    null,
                    null
            );
        }

        if (responseBodyText == null || responseBodyText.isBlank()) {
            return new MappedResponse(
                    FbrDocumentState.OUTCOME_UNKNOWN,
                    null,
                    null,
                    null,
                    null,
                    "Empty HTTP 200 response received from FBR",
                    "RESPONSE_RECEIVED",
                    null,
                    null
            );
        }

        try {
            final JsonNode root = objectMapper.readTree(responseBodyText);

            final String invoiceNumber = root.has("invoiceNumber") && !root.get("invoiceNumber").isNull()
                    ? root.get("invoiceNumber").asText().trim() : "";
            final String dated = root.has("dated") && !root.get("dated").isNull()
                    ? root.get("dated").asText().trim() : null;

            final JsonNode valNode = root.get("validationResponse");
            final String topStatusCode = valNode != null && valNode.has("statusCode") && !valNode.get("statusCode").isNull()
                    ? valNode.get("statusCode").asText().trim() : "";
            final String topStatus = valNode != null && valNode.has("status") && !valNode.get("status").isNull()
                    ? valNode.get("status").asText().trim() : "";
            final String topError = valNode != null && valNode.has("error") && !valNode.get("error").isNull()
                    ? valNode.get("error").asText().trim() : "";

            // DI v1.12 nests invoiceStatuses inside validationResponse (sections 4.1.3-4.1.5); accept top level too.
            final JsonNode nestedItems = valNode != null ? valNode.get("invoiceStatuses") : null;
            final JsonNode itemsNode = nestedItems != null && !nestedItems.isNull()
                    ? nestedItems : root.get("invoiceStatuses");
            final List<String> errors = new ArrayList<>();
            if (!topError.isBlank()) {
                errors.add(topError);
            }

            int validItemCount = 0;
            int invalidItemCount = 0;
            final Set<Integer> seenOrdinals = new HashSet<>();

            if (itemsNode != null && itemsNode.isArray()) {
                for (final JsonNode item : itemsNode) {
                    final int sNo = item.has("itemSNo") ? item.get("itemSNo").asInt() : -1;
                    seenOrdinals.add(sNo);

                    final String itemStatusCode = item.has("statusCode") && !item.get("statusCode").isNull()
                            ? item.get("statusCode").asText().trim() : "";
                    final String itemInvoiceNo = item.has("invoiceNo") && !item.get("invoiceNo").isNull()
                            ? item.get("invoiceNo").asText().trim() : "";
                    final String itemErr = item.has("error") && !item.get("error").isNull()
                            ? item.get("error").asText().trim() : "";

                    if ("00".equals(itemStatusCode) || "Valid".equalsIgnoreCase(item.path("status").asText())) {
                        if (!itemInvoiceNo.isBlank()) {
                            validItemCount++;
                        } else {
                            invalidItemCount++;
                        }
                    } else {
                        invalidItemCount++;
                        if (!itemErr.isBlank() && !errors.contains(itemErr)) {
                            errors.add("Line " + sNo + ": " + itemErr);
                        }
                    }
                }
            }

            final String errorsJson = !errors.isEmpty() ? objectMapper.writeValueAsString(errors) : null;
            final String itemsJson = itemsNode != null ? objectMapper.writeValueAsString(itemsNode) : null;

            final boolean isTopValid = "00".equals(topStatusCode) || "Valid".equalsIgnoreCase(topStatus);
            final boolean hasHeaderId = !invoiceNumber.isBlank();

            // Strict ACCEPTED criteria:
            // 1. Non-empty top-level invoiceNumber
            // 2. Top-level statusCode "00" or Valid
            // 3. Exactly expectedItemCount valid items with issued line IDs, zero invalid items
            if (hasHeaderId && isTopValid && invalidItemCount == 0 && validItemCount == expectedItemCount) {
                return new MappedResponse(
                        FbrDocumentState.ACCEPTED,
                        invoiceNumber,
                        dated,
                        topStatusCode,
                        topStatus,
                        null,
                        "RESPONSE_RECEIVED",
                        null,
                        itemsJson
                );
            }

            // Definite REJECTED criteria:
            // Top-level invalid or items invalid, NO header ID, NO valid item IDs issued
            if (!hasHeaderId && validItemCount == 0) {
                final String actionMsg = !errors.isEmpty()
                        ? String.join("; ", errors)
                        : "Invoice rejected by FBR (" + topStatus + ")";
                return new MappedResponse(
                        FbrDocumentState.REJECTED,
                        null,
                        dated,
                        topStatusCode,
                        topStatus,
                        actionMsg,
                        "RESPONSE_RECEIVED",
                        errorsJson,
                        itemsJson
                );
            }

            // Mixed issuance / discrepancies -> OUTCOME_UNKNOWN (never blind resend)
            final String unknownReason = "Discrepancy in FBR response: headerId=" + hasHeaderId
                    + ", validItems=" + validItemCount + "/" + expectedItemCount
                    + ", invalidItems=" + invalidItemCount;
            log.warn(unknownReason);

            return new MappedResponse(
                    FbrDocumentState.OUTCOME_UNKNOWN,
                    hasHeaderId ? invoiceNumber : null,
                    dated,
                    topStatusCode,
                    topStatus,
                    unknownReason,
                    "RESPONSE_RECEIVED",
                    errorsJson,
                    itemsJson
            );

        } catch (final Exception e) {
            log.error("Failed to parse FBR DI v1.12 response body: {}", e.getMessage(), e);
            return new MappedResponse(
                    FbrDocumentState.OUTCOME_UNKNOWN,
                    null,
                    null,
                    null,
                    null,
                    "Malformed response from FBR gateway: " + e.getMessage(),
                    "RESPONSE_RECEIVED",
                    null,
                    null
            );
        }
    }

}

