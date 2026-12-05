package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.product.SalesTaxTreatment;
import com.sastapos.sasta_pos.product.TaxClassification;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Pure mapper converting canonical FbrDocument and posting snapshots to exact DI v1.12 wire format.
 * Implements UC 14c and Section 7 of the FBR integration plan.
 */
@Component
@Slf4j
public class FbrRequestMapper {

    private static final java.time.ZoneId PAKISTAN = java.time.ZoneId.of("Asia/Karachi");

    private final ObjectMapper objectMapper;

    private static final Map<String, String> PROVINCE_MAP = Map.of(
            "PB", "Punjab",
            "SD", "Sindh",
            "KP", "Khyber Pakhtunkhwa",
            "BA", "Balochistan",
            "IS", "Islamabad",
            "ICT", "Islamabad",
            "GB", "Gilgit-Baltistan",
            "AJK", "Azad Jammu and Kashmir"
    );

    private static final Map<String, String> UOM_MAP = Map.of(
            "pcs", "Pieces",
            "kg", "KG",
            "g", "Gram",
            "l", "Liter",
            "pack", "Packs",
            "dz", "Dozen"
    );

    public record MappedRequest(
            FbrDiV112Request requestObject,
            String requestBodyText,
            String requestHash
    ) {
    }

    public FbrRequestMapper() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.configure(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN, true);
    }

    public MappedRequest mapToWireFormat(final FbrDocument document) {
        try {
            final JsonNode root = objectMapper.readTree(document.getSourceSnapshotJson());
            final JsonNode configNode = document.getPostingConfigJson() != null && !document.getPostingConfigJson().isBlank()
                    ? objectMapper.readTree(document.getPostingConfigJson()) : null;

            // 1. Invoice Type
            final String invoiceType;
            if (document.getSourceKind() == FbrSourceKind.SALE_VOID
                    || document.getSourceKind() == FbrSourceKind.SALE_RETURN
                    || document.getSourceKind() == FbrSourceKind.PURCHASE_RETURN) {
                invoiceType = "Debit Note";
            } else {
                invoiceType = "Sale Invoice";
            }

            // 2. Invoice Date
            String invoiceDate = null;
            if (root.has("invoiceDate") && !root.get("invoiceDate").isNull()) {
                invoiceDate = root.get("invoiceDate").asText();
            } else if (root.has("soldAt") && !root.get("soldAt").isNull()) {
                invoiceDate = pakistanDate(root.get("soldAt").asText());
            }
            if (invoiceDate == null || invoiceDate.isBlank()) {
                invoiceDate = java.time.LocalDate.now(PAKISTAN).toString();
            }

            // 3. Seller Details
            final JsonNode sellerNode = root.get("seller");
            String sellerNTN = document.getTaxpayerIdentity();
            String sellerName = document.getStore() != null ? document.getStore().getName() : "Sasta POS Store";
            String sellerProvince = "Punjab";
            String sellerAddress = document.getStore() != null && document.getStore().getAddress() != null
                    ? document.getStore().getAddress() : "Business Premises";

            if (sellerNode != null) {
                if (sellerNode.has("ntn") && !sellerNode.get("ntn").isNull()) {
                    sellerNTN = sellerNode.get("ntn").asText();
                } else if (sellerNode.has("cnic") && !sellerNode.get("cnic").isNull()) {
                    sellerNTN = sellerNode.get("cnic").asText();
                }
                if (sellerNode.has("name") && !sellerNode.get("name").isNull()) {
                    sellerName = sellerNode.get("name").asText();
                }
                if (sellerNode.has("province") && !sellerNode.get("province").isNull()) {
                    sellerProvince = normalizeProvince(sellerNode.get("province").asText());
                }
                if (sellerNode.has("address") && !sellerNode.get("address").isNull() && !sellerNode.get("address").asText().isBlank()) {
                    sellerAddress = sellerNode.get("address").asText();
                }
            }
            sellerNTN = sanitizeIdentity(sellerNTN);

            // 4. Buyer Details
            final JsonNode buyerNode = root.get("buyer");
            String buyerRegType = "Unregistered";
            String buyerNTN = null;
            String buyerName = "Walk-in Customer";
            String buyerProvince = sellerProvince;
            String buyerAddress = "Local Market";

            if (buyerNode != null) {
                if (buyerNode.has("registrationType") && !buyerNode.get("registrationType").isNull()) {
                    final String rawReg = buyerNode.get("registrationType").asText();
                    buyerRegType = "REGISTERED".equalsIgnoreCase(rawReg) ? "Registered" : "Unregistered";
                }
                if (buyerNode.has("ntnCnic") && !buyerNode.get("ntnCnic").isNull() && !buyerNode.get("ntnCnic").asText().isBlank()) {
                    buyerNTN = sanitizeIdentity(buyerNode.get("ntnCnic").asText());
                } else if (buyerNode.has("ntn") && !buyerNode.get("ntn").isNull()) {
                    buyerNTN = sanitizeIdentity(buyerNode.get("ntn").asText());
                } else if (buyerNode.has("cnic") && !buyerNode.get("cnic").isNull()) {
                    buyerNTN = sanitizeIdentity(buyerNode.get("cnic").asText());
                }
                if (buyerNode.has("name") && !buyerNode.get("name").isNull() && !buyerNode.get("name").asText().isBlank()) {
                    buyerName = buyerNode.get("name").asText();
                }
                if (buyerNode.has("province") && !buyerNode.get("province").isNull()) {
                    buyerProvince = normalizeProvince(buyerNode.get("province").asText());
                }
                if (buyerNode.has("address") && !buyerNode.get("address").isNull() && !buyerNode.get("address").asText().isBlank()) {
                    buyerAddress = buyerNode.get("address").asText();
                }
            }

            // 5. Invoice Reference Number
            String invoiceRefNo = "";
            if ("Debit Note".equals(invoiceType) && document.getOriginalDocument() != null) {
                invoiceRefNo = document.getOriginalDocument().getFbrInvoiceId() != null
                        ? document.getOriginalDocument().getFbrInvoiceId() : "";
            }

            // 6. Scenario ID (sandbox testing profile)
            String scenarioId = null;
            if (configNode != null && configNode.has("scenarioId") && !configNode.get("scenarioId").isNull()) {
                scenarioId = configNode.get("scenarioId").asText();
            } else if (root.has("scenarioId") && !root.get("scenarioId").isNull()) {
                scenarioId = root.get("scenarioId").asText();
            } else if ("SANDBOX".equalsIgnoreCase(document.getEnvironment())) {
                // FBR's sandbox requires one scenario per invoice; production must not send one.
                scenarioId = sandboxScenario(root.get("items"));
            }

            // 7. Items
            final List<FbrDiV112Item> mappedItems = new ArrayList<>();
            final JsonNode itemsNode = root.get("items");
            if (itemsNode != null && itemsNode.isArray()) {
                int ordinal = 1;
                for (final JsonNode item : itemsNode) {
                    final String rawPct = item.has("pctCode") && !item.get("pctCode").isNull()
                            ? item.get("pctCode").asText() : "1101.00.10";
                    final String dottedHsCode = formatDottedHsCode(rawPct);
                    final String productDesc = item.has("productName") && !item.get("productName").isNull()
                            ? item.get("productName").asText() : "General Supply";

                    final BigDecimal quantity = getDecimal(item, "quantity", BigDecimal.ONE).setScale(2, RoundingMode.HALF_UP);
                    final BigDecimal taxableAmount = getDecimal(item, "taxableAmount",
                            getDecimal(item, "valueSalesExcludingST", BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
                    final BigDecimal salesTaxAmount = getDecimal(item, "salesTaxAmount",
                            getDecimal(item, "salesTaxApplicable",
                                    getDecimal(item, "taxAmount", BigDecimal.ZERO))).setScale(2, RoundingMode.HALF_UP);

                    final BigDecimal fixedRetail = getDecimal(item, "retailPrice",
                            getDecimal(item, "fixedNotifiedValueOrRetailPrice", BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
                    final BigDecimal withheld = getDecimal(item, "salesTaxWithheldAmount",
                            getDecimal(item, "salesTaxWithheldAtSource", BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
                    final BigDecimal extraTax = getDecimal(item, "extraTaxAmount",
                            getDecimal(item, "extraTax", BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
                    final BigDecimal furtherTax = getDecimal(item, "furtherTaxAmount",
                            getDecimal(item, "furtherTax", BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
                    final BigDecimal fedPayable = getDecimal(item, "fedAmount",
                            getDecimal(item, "fedPayable", BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
                    final BigDecimal discount = getDecimal(item, "discountAmount",
                            getDecimal(item, "discount", BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);

                    final BigDecimal lineTotal = getDecimal(item, "lineTotal",
                            getDecimal(item, "totalValues", taxableAmount.add(salesTaxAmount).add(furtherTax).add(extraTax).add(fedPayable)))
                            .setScale(2, RoundingMode.HALF_UP);

                    final TaxClassification classification = classificationOf(item);
                    final String rateDesc = formatRateDesc(item, classification);
                    final String uomDesc = formatUom(item);
                    final String saleType = item.has("saleType") && !item.get("saleType").isNull()
                            && !item.get("saleType").asText().isBlank()
                            ? item.get("saleType").asText() : SalesTaxTreatment.fbrSaleType(classification);
                    final String sroScheduleNo = item.has("sroScheduleNo") && !item.get("sroScheduleNo").isNull()
                            ? item.get("sroScheduleNo").asText() : "";
                    final String sroItemSerialNo = item.has("sroItemSerialNo") && !item.get("sroItemSerialNo").isNull()
                            ? item.get("sroItemSerialNo").asText() : "";

                    mappedItems.add(new FbrDiV112Item(
                            ordinal++,
                            dottedHsCode,
                            productDesc,
                            rateDesc,
                            uomDesc,
                            quantity,
                            taxableAmount,
                            salesTaxAmount,
                            fixedRetail,
                            withheld,
                            extraTax,
                            furtherTax,
                            fedPayable,
                            discount,
                            saleType,
                            sroScheduleNo,
                            sroItemSerialNo,
                            lineTotal
                    ));
                }
            }

            final FbrDiV112Request request = new FbrDiV112Request(
                    invoiceType,
                    invoiceDate,
                    sellerNTN,
                    sellerName,
                    sellerProvince,
                    sellerAddress,
                    buyerNTN,
                    buyerName,
                    buyerProvince,
                    buyerAddress,
                    buyerRegType,
                    invoiceRefNo,
                    scenarioId,
                    mappedItems
            );

            final String bodyText = objectMapper.writeValueAsString(request);
            final String hash = sha256(bodyText);

            return new MappedRequest(request, bodyText, hash);

        } catch (final Exception e) {
            log.error("Failed to map canonical FbrDocument {} to DI v1.12 wire format", document.getId(), e);
            throw new IllegalStateException("Failed to map FbrDocument " + document.getId() + " to DI v1.12 format: " + e.getMessage(), e);
        }
    }

    private String formatDottedHsCode(final String raw) {
        if (raw == null) {
            return "0000.00.00";
        }
        final String clean = raw.trim();
        if (clean.contains(".")) {
            return clean;
        }
        // Dotted format: 8 digits -> 4.2.2 (e.g. 11010010 -> 1101.00.10)
        if (clean.length() == 8) {
            return clean.substring(0, 4) + "." + clean.substring(4, 6) + "." + clean.substring(6, 8);
        }
        return clean;
    }

    private String normalizeProvince(final String raw) {
        if (raw == null || raw.isBlank()) {
            return "Punjab";
        }
        final String upper = raw.trim().toUpperCase();
        return PROVINCE_MAP.getOrDefault(upper, raw.trim());
    }

    private String formatUom(final JsonNode item) {
        if (item.has("uoM") && !item.get("uoM").isNull() && !item.get("uoM").asText().isBlank()) {
            return item.get("uoM").asText();
        }
        if (item.has("uom") && !item.get("uom").isNull() && !item.get("uom").asText().isBlank()) {
            final String code = item.get("uom").asText().toLowerCase();
            return UOM_MAP.getOrDefault(code, item.get("uom").asText());
        }
        if (item.has("uomSnapshot") && !item.get("uomSnapshot").isNull() && !item.get("uomSnapshot").asText().isBlank()) {
            final String code = item.get("uomSnapshot").asText().toLowerCase();
            return UOM_MAP.getOrDefault(code, item.get("uomSnapshot").asText());
        }
        return "Pieces";
    }

    /**
     * Sandbox scenario for a retail sale, chosen from its goods' treatment (SN026 standard, SN027 3rd
     * Schedule, SN028 reduced). An invoice carries one scenario, so a mixed cart uses the first line's.
     */
    static String sandboxScenario(final JsonNode items) {
        final JsonNode first = items != null && items.isArray() && !items.isEmpty() ? items.get(0) : null;
        return SalesTaxTreatment.retailScenario(first == null ? TaxClassification.STANDARD_RATED : classificationOf(first));
    }

    private static TaxClassification classificationOf(final JsonNode item) {
        if (item.has("taxClassification") && !item.get("taxClassification").isNull()) {
            try {
                return TaxClassification.valueOf(item.get("taxClassification").asText());
            } catch (final IllegalArgumentException ignored) {
                // Unknown value from an old snapshot: fall back to the default treatment.
            }
        }
        return TaxClassification.STANDARD_RATED;
    }

    private String formatRateDesc(final JsonNode item, final TaxClassification classification) {
        if (item.has("rate") && !item.get("rate").isNull() && !item.get("rate").asText().isBlank()) {
            return item.get("rate").asText();
        }
        if (classification == TaxClassification.EXEMPT) {
            return "Exempt";
        }
        if (item.has("salesTaxRate") && !item.get("salesTaxRate").isNull()) {
            final BigDecimal rate = new BigDecimal(item.get("salesTaxRate").asText());
            return formatPercent(rate);
        }
        if (item.has("taxRate") && !item.get("taxRate").isNull()) {
            final BigDecimal rate = new BigDecimal(item.get("taxRate").asText());
            return formatPercent(rate);
        }
        return "18%";
    }

    private String formatPercent(final BigDecimal rate) {
        // Fractions (0.1800 -> 18%, 0.1750 -> 17.5%) or percentages (18.0000 -> 18%).
        final BigDecimal pct = rate.compareTo(BigDecimal.ONE) <= 0 && rate.compareTo(BigDecimal.ZERO) > 0
                ? rate.multiply(new BigDecimal("100"))
                : rate;
        return pct.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
    }

    /**
     * Invoice date of a sale timestamp in Pakistan time: a sale at 01:00 PKT is dated that day,
     * not the previous UTC day. Timestamps without an offset are already local.
     */
    static String pakistanDate(final String soldAt) {
        if (soldAt == null || soldAt.isBlank()) {
            return null;
        }
        try {
            return java.time.OffsetDateTime.parse(soldAt).atZoneSameInstant(PAKISTAN).toLocalDate().toString();
        } catch (final java.time.format.DateTimeParseException e) {
            return soldAt.length() >= 10 ? soldAt.substring(0, 10) : null;
        }
    }

    private BigDecimal getDecimal(final JsonNode node, final String fieldName, final BigDecimal defaultValue) {
        if (node != null && node.has(fieldName) && !node.get(fieldName).isNull()) {
            try {
                return new BigDecimal(node.get(fieldName).asText());
            } catch (final Exception ignored) {
            }
        }
        return defaultValue;
    }

    private String sanitizeIdentity(final String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("-", "").trim();
    }

    private String sha256(final String text) {
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            final byte[] hash = md.digest(text.getBytes(StandardCharsets.UTF_8));
            final StringBuilder hexString = new StringBuilder();
            for (final byte b : hash) {
                final String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (final Exception e) {
            throw new RuntimeException("SHA-256 calculation failed", e);
        }
    }

}

