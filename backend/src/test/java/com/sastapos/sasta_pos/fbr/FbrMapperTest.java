package com.sastapos.sasta_pos.fbr;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class FbrMapperTest {

    private final FbrRequestMapper requestMapper = new FbrRequestMapper();
    private final FbrResponseMapper responseMapper = new FbrResponseMapper();

    @Test
    @DisplayName("Maps canonical FbrDocument to exact DI v1.12 wire format")
    void testRequestMapperDiV112WireFormat() {
        final FbrDocument doc = new FbrDocument();
        doc.setId(UUID.randomUUID());
        doc.setSourceKind(FbrSourceKind.SALE);
        doc.setTaxpayerIdentity("12345678");
        doc.setEnvironment("SANDBOX");
        doc.setSourceSnapshotJson("""
                {
                    "invoiceNumber": "INV-1001",
                    "invoiceDate": "2026-11-02",
                    "soldAt": "2026-11-02T14:30:00Z",
                    "seller": {
                        "name": "Al-Madina Cash & Carry",
                        "ntn": "1234567-8",
                        "strn": "1234567890123",
                        "province": "PB",
                        "address": "Shop 4, Commercial Market, Rawalpindi"
                    },
                    "buyer": {
                        "name": "Gulberg Wholesale Store",
                        "registrationType": "REGISTERED",
                        "ntnCnic": "7654321-0",
                        "province": "Punjab",
                        "address": "Main Boulevard, Lahore"
                    },
                    "items": [
                        {
                            "itemSNo": 1,
                            "productName": "Super Basmati Rice 25kg",
                            "pctCode": "10063010",
                            "uoM": "KG",
                            "quantity": "50.00",
                            "unitPrice": "200.00",
                            "taxableAmount": "10000.00",
                            "salesTaxRate": "0.1800",
                            "salesTaxAmount": "1800.00",
                            "discountAmount": "0.00",
                            "furtherTaxAmount": "0.00",
                            "extraTaxAmount": "0.00",
                            "fedAmount": "0.00",
                            "retailPrice": "0.00",
                            "lineTotal": "11800.00",
                            "saleType": "Goods at standard rate"
                        }
                    ]
                }
                """);
        doc.setPostingConfigJson("""
                {"reportingEnabled":true,"environment":"SANDBOX","scenarioId":"SN001"}
                """);

        final FbrRequestMapper.MappedRequest mapped = requestMapper.mapToWireFormat(doc);

        assertThat(mapped).isNotNull();
        assertThat(mapped.requestBodyText()).isNotBlank();
        assertThat(mapped.requestHash()).isNotBlank();

        final FbrDiV112Request req = mapped.requestObject();
        assertThat(req.invoiceType()).isEqualTo("Sale Invoice");
        assertThat(req.invoiceDate()).isEqualTo("2026-11-02");
        assertThat(req.sellerNTNCNIC()).isEqualTo("12345678");
        assertThat(req.sellerBusinessName()).isEqualTo("Al-Madina Cash & Carry");
        assertThat(req.sellerProvince()).isEqualTo("Punjab");
        assertThat(req.sellerAddress()).isEqualTo("Shop 4, Commercial Market, Rawalpindi");
        assertThat(req.buyerRegistrationType()).isEqualTo("Registered");
        assertThat(req.buyerNTNCNIC()).isEqualTo("76543210");
        assertThat(req.buyerBusinessName()).isEqualTo("Gulberg Wholesale Store");
        assertThat(req.buyerProvince()).isEqualTo("Punjab");
        assertThat(req.buyerAddress()).isEqualTo("Main Boulevard, Lahore");
        assertThat(req.scenarioId()).isEqualTo("SN001");
        assertThat(req.invoiceRefNo()).isEmpty();

        assertThat(req.items()).hasSize(1);
        final FbrDiV112Item item = req.items().get(0);
        assertThat(item.itemSNo()).isEqualTo(1);
        assertThat(item.hsCode()).isEqualTo("1006.30.10"); // Dotted PCT code
        assertThat(item.productDescription()).isEqualTo("Super Basmati Rice 25kg");
        assertThat(item.uoM()).isEqualTo("KG");
        assertThat(item.rate()).isEqualTo("18%");
        assertThat(item.quantity()).isEqualByComparingTo(new BigDecimal("50.00"));
        assertThat(item.valueSalesExcludingST()).isEqualByComparingTo(new BigDecimal("10000.00"));
        assertThat(item.salesTaxApplicable()).isEqualByComparingTo(new BigDecimal("1800.00"));
        assertThat(item.totalValues()).isEqualByComparingTo(new BigDecimal("11800.00"));

        // Verify JSON string contains exact wire keys and dotted PCT code
        assertThat(mapped.requestBodyText()).contains("\"invoiceType\":\"Sale Invoice\"");
        assertThat(mapped.requestBodyText()).contains("\"buyerRegistrationType\":\"Registered\"");
        assertThat(mapped.requestBodyText()).contains("\"hsCode\":\"1006.30.10\"");
    }

    @Test
    @DisplayName("Maps sale return/void to Debit Note wire invoiceType")
    void testRequestMapperReturnMapsToDebitNote() {
        final FbrDocument orig = new FbrDocument();
        orig.setFbrInvoiceId("FBR-INV-ORIG-12345");

        final FbrDocument doc = new FbrDocument();
        doc.setId(UUID.randomUUID());
        doc.setSourceKind(FbrSourceKind.SALE_RETURN);
        doc.setOriginalDocument(orig);
        doc.setTaxpayerIdentity("12345678");
        doc.setEnvironment("SANDBOX");
        doc.setSourceSnapshotJson("""
                {
                    "invoiceNumber": "RET-2001",
                    "invoiceDate": "2026-11-03",
                    "seller": {"name": "Test Store"},
                    "items": [{"pctCode": "1101.00.10", "quantity": "1.00", "taxableAmount": "100.00", "salesTaxAmount": "18.00"}]
                }
                """);

        final FbrRequestMapper.MappedRequest mapped = requestMapper.mapToWireFormat(doc);
        assertThat(mapped.requestObject().invoiceType()).isEqualTo("Debit Note");
        assertThat(mapped.requestObject().invoiceRefNo()).isEqualTo("FBR-INV-ORIG-12345");
    }

    @Test
    @DisplayName("ResponseMapper: valid response with invoice number and valid items maps to ACCEPTED")
    void testResponseMapperAccepted() {
        final String rawResponse = """
                {
                    "invoiceNumber": "FBR-INV-998877",
                    "dated": "2026-11-02 15:45:00",
                    "validationResponse": {
                        "statusCode": "00",
                        "status": "Valid",
                        "errorCode": "",
                        "error": ""
                    },
                    "invoiceStatuses": [
                        {
                            "itemSNo": 1,
                            "statusCode": "00",
                            "status": "Valid",
                            "invoiceNo": "FBR-ITEM-001",
                            "errorCode": "",
                            "error": ""
                        }
                    ]
                }
                """;

        final FbrResponseMapper.MappedResponse mapped = responseMapper.mapResponse(200, rawResponse, 1);
        assertThat(mapped.outcome()).isEqualTo(FbrDocumentState.ACCEPTED);
        assertThat(mapped.fbrInvoiceId()).isEqualTo("FBR-INV-998877");
        assertThat(mapped.fbrDatedRaw()).isEqualTo("2026-11-02 15:45:00");
        assertThat(mapped.actionableErrorMessage()).isNull();
        assertThat(mapped.transportCertainty()).isEqualTo("RESPONSE_RECEIVED");
    }

    @Test
    @DisplayName("ResponseMapper: invalid validation response with no issued IDs maps to REJECTED")
    void testResponseMapperRejected() {
        final String rawResponse = """
                {
                    "invoiceNumber": "",
                    "dated": "2026-11-02 15:45:00",
                    "validationResponse": {
                        "statusCode": "01",
                        "status": "Invalid",
                        "errorCode": "ERR_PCT_INVALID",
                        "error": "PCT code 9999.99.99 is not registered"
                    },
                    "invoiceStatuses": [
                        {
                            "itemSNo": 1,
                            "statusCode": "01",
                            "status": "Invalid",
                            "invoiceNo": "",
                            "errorCode": "ERR_PCT_INVALID",
                            "error": "PCT code 9999.99.99 is not registered"
                        }
                    ]
                }
                """;

        final FbrResponseMapper.MappedResponse mapped = responseMapper.mapResponse(200, rawResponse, 1);
        assertThat(mapped.outcome()).isEqualTo(FbrDocumentState.REJECTED);
        assertThat(mapped.fbrInvoiceId()).isNull();
        assertThat(mapped.actionableErrorMessage()).contains("PCT code 9999.99.99 is not registered");
    }

    @Test
    @DisplayName("ResponseMapper: mixed valid and invalid item statuses map to OUTCOME_UNKNOWN")
    void testResponseMapperMixedOutcomeUnknown() {
        final String rawResponse = """
                {
                    "invoiceNumber": "FBR-INV-PARTIAL",
                    "dated": "2026-11-02 15:45:00",
                    "validationResponse": {
                        "statusCode": "00",
                        "status": "Valid",
                        "errorCode": "",
                        "error": ""
                    },
                    "invoiceStatuses": [
                        {
                            "itemSNo": 1,
                            "statusCode": "00",
                            "status": "Valid",
                            "invoiceNo": "FBR-ITEM-001"
                        },
                        {
                            "itemSNo": 2,
                            "statusCode": "01",
                            "status": "Invalid",
                            "invoiceNo": "",
                            "error": "Second item rejected"
                        }
                    ]
                }
                """;

        final FbrResponseMapper.MappedResponse mapped = responseMapper.mapResponse(200, rawResponse, 2);
        assertThat(mapped.outcome()).isEqualTo(FbrDocumentState.OUTCOME_UNKNOWN);
        assertThat(mapped.actionableErrorMessage()).contains("Discrepancy in FBR response");
    }

    @Test
    @DisplayName("ResponseMapper: HTTP 500 error maps to OUTCOME_UNKNOWN")
    void testResponseMapperHttp500OutcomeUnknown() {
        final FbrResponseMapper.MappedResponse mapped = responseMapper.mapResponse(
                500,
                "{\"error\":\"Internal Server Error\"}",
                1
        );
        assertThat(mapped.outcome()).isEqualTo(FbrDocumentState.OUTCOME_UNKNOWN);
        assertThat(mapped.actionableErrorMessage()).contains("FBR gateway error: HTTP 500");
    }

    @Test
    @DisplayName("ResponseMapper: HTTP 401 Unauthorized maps to REJECTED (unauthorized credentials)")
    void testResponseMapperHttp401Rejected() {
        final FbrResponseMapper.MappedResponse mapped = responseMapper.mapResponse(
                401,
                "{\"message\":\"Invalid Bearer Token\"}",
                1
        );
        assertThat(mapped.outcome()).isEqualTo(FbrDocumentState.REJECTED);
        assertThat(mapped.actionableErrorMessage()).contains("FBR credential authorization rejected");
    }

}

