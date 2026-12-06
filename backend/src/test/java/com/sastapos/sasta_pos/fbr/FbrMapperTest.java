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
    @DisplayName("Phase 1: maps a checkout snapshot (v2) with tax amount, FBR unit, discount and treatment")
    void testRequestMapperCheckoutSnapshotV2() {
        final FbrDocument doc = new FbrDocument();
        doc.setId(UUID.randomUUID());
        doc.setSourceKind(FbrSourceKind.SALE);
        doc.setTaxpayerIdentity("1234567-8");
        doc.setEnvironment("PRODUCTION");
        // Shape written by the desktop checkout (sale.repository.ts, snapshot schema 2).
        doc.setSourceSnapshotJson("""
                {
                    "invoiceNumber": "INV-123",
                    "soldAt": "2026-10-13T20:30:00.000Z",
                    "seller": {"name": "Al-Madina Traders", "ntn": "1234567-8", "province": "SD", "address": "Saddar, Karachi"},
                    "buyer": {"name": "Walk-in Customer", "registrationType": "UNREGISTERED", "province": "SD"},
                    "items": [{
                        "productName": "Cooking Oil 1L", "pctCode": "15171090", "quantity": "2.00",
                        "uom": "pcs", "uoM": "Liter", "salesTaxRate": "0.1750",
                        "taxableAmount": "200.00", "salesTaxAmount": "35.00", "discountAmount": "10.00",
                        "furtherTaxAmount": "0.00", "extraTaxAmount": "0.00",
                        "taxClassification": "THIRD_SCHEDULE", "sroScheduleNo": "THIRD SCHEDULE",
                        "retailPrice": "250.00", "lineTotal": "235.00"
                    }]
                }
                """);

        final FbrDiV112Request req = requestMapper.mapToWireFormat(doc).requestObject();

        // 01:30 on 14 Oct in Karachi is 20:30 on 13 Oct UTC: FBR must see the local date.
        assertThat(req.invoiceDate()).isEqualTo("2026-10-14");
        assertThat(req.sellerNTNCNIC()).isEqualTo("12345678");
        assertThat(req.sellerProvince()).isEqualTo("Sindh");
        assertThat(req.buyerProvince()).isEqualTo("Sindh");

        final FbrDiV112Item item = req.items().get(0);
        assertThat(item.hsCode()).isEqualTo("1517.10.90");
        assertThat(item.uoM()).isEqualTo("Liter");
        assertThat(item.rate()).isEqualTo("17.5%");
        assertThat(item.valueSalesExcludingST()).isEqualByComparingTo("200.00");
        assertThat(item.salesTaxApplicable()).isEqualByComparingTo("35.00");
        assertThat(item.discount()).isEqualByComparingTo("10.00");
        assertThat(item.fixedNotifiedValueOrRetailPrice()).isEqualByComparingTo("250.00");
        assertThat(item.sroScheduleNo()).isEqualTo("THIRD SCHEDULE");
        assertThat(item.totalValues()).isEqualByComparingTo("235.00");
    }

    @Test
    @DisplayName("Phase 1: invoice dates use Pakistan time for UTC and offset timestamps")
    void testPakistanInvoiceDate() {
        assertThat(FbrRequestMapper.pakistanDate("2026-10-13T20:30:00Z")).isEqualTo("2026-10-14");
        assertThat(FbrRequestMapper.pakistanDate("2026-10-13T18:59:59Z")).isEqualTo("2026-10-13");
        assertThat(FbrRequestMapper.pakistanDate("2026-10-14T01:30:00+05:00")).isEqualTo("2026-10-14");
        // A local timestamp without an offset is already in store time.
        assertThat(FbrRequestMapper.pakistanDate("2026-10-13T23:30:00")).isEqualTo("2026-10-13");
        assertThat(FbrRequestMapper.pakistanDate(null)).isNull();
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
    @DisplayName("ResponseMapper: DI v1.12 PDF samples with invoiceStatuses nested in validationResponse")
    void testResponseMapperOfficialNestedSamples() {
        // Section 4.1.3 Sample JSON Valid Response, verbatim.
        final String valid = """
                {
                    "invoiceNumber": "7000007DI1747119701593",
                    "dated": "2025-05-13 12:01:41",
                    "validationResponse": {
                        "statusCode": "00",
                        "status": "Valid",
                        "error": "",
                        "invoiceStatuses": [
                            {
                                "itemSNo": "1",
                                "statusCode": "00",
                                "status": "Valid",
                                "invoiceNo": "7000007DI1747119701593-1",
                                "errorCode": "",
                                "error": ""
                            }
                        ]
                    }
                }
                """;
        final FbrResponseMapper.MappedResponse accepted = responseMapper.mapResponse(200, valid, 1);
        assertThat(accepted.outcome()).isEqualTo(FbrDocumentState.ACCEPTED);
        assertThat(accepted.fbrInvoiceId()).isEqualTo("7000007DI1747119701593");

        // Section 4.1.4 Sample JSON Invalid Response 1 (header error).
        final String headerInvalid = """
                {
                    "dated": "2025-05-13 13:09:05",
                    "validationResponse": {
                        "statusCode": "01",
                        "status": "Invalid",
                        "errorCode": "0052",
                        "error": "Provide proper HS Code with invoice no. null",
                        "invoiceStatuses": null
                    }
                }
                """;
        final FbrResponseMapper.MappedResponse rejected = responseMapper.mapResponse(200, headerInvalid, 1);
        assertThat(rejected.outcome()).isEqualTo(FbrDocumentState.REJECTED);
        assertThat(rejected.actionableErrorMessage()).contains("Provide proper HS Code");

        // Section 4.1.5 Sample JSON Invalid Response 2 (item error under a top-level "00").
        final String itemInvalid = """
                {
                    "dated": "2025-05-13 13:10:00",
                    "validationResponse": {
                        "statusCode": "00",
                        "status": "invalid",
                        "error": "",
                        "invoiceStatuses": [
                            {
                                "itemSNo": "1",
                                "statusCode": "01",
                                "status": "Invalid",
                                "invoiceNo": null,
                                "errorCode": "0046",
                                "error": "Provide rate."
                            }
                        ]
                    }
                }
                """;
        final FbrResponseMapper.MappedResponse itemRejected = responseMapper.mapResponse(200, itemInvalid, 1);
        assertThat(itemRejected.outcome()).isEqualTo(FbrDocumentState.REJECTED);
        assertThat(itemRejected.actionableErrorMessage()).contains("Provide rate.");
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

