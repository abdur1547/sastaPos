package com.sastapos.sasta_pos.tax_ledger;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.customer.BuyerType;
import com.sastapos.sasta_pos.sale.support.SaleApiTestBase;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.TaxpayerCategory;
import com.sastapos.sasta_pos.tax_ledger.dto.TaxSummaryDTO;
import com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasure;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

public class TaxReportsApiTests extends SaleApiTestBase {

    @Autowired
    private TaxLedgerService taxLedgerService;

    private static final String TAX_PERIOD = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));

    @Test
    @DisplayName("UC 7a: FBR Annexure C (Sales Register) CSV and PDF Export")
    void testAnnexureCSalesRegister() {
        final StoreOwner owner = createStore();

        // Configure store with STRN and NTN
        final Store store = storeRepository.findById(owner.storeId()).orElseThrow();
        store.setStrn("1234567890123");
        store.setNtn("1234567-8");
        store.setSalesTaxRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        store.setTaxpayerCategory(TaxpayerCategory.INDIVIDUAL);
        storeRepository.saveAndFlush(store);

        // Product with 18% standard GST and 8-digit PCT code
        final UnitsOfMeasure unit = seedUnit(false);
        final UUID tax18Id = taxCategoryRepository.findByCodeIgnoreCase("GST18")
                .map(com.sastapos.sasta_pos.tax_category.TaxCategory::getId)
                .orElseGet(() -> seedTaxCategory(18.0).getId());

        final UUID prod = createProduct(owner.token(), productJson(
                "Standard Basmati Rice 25kg", null, null, "1006.3010",
                "100.00", "1000", unit.getId(), "[\"" + tax18Id + "\"]"));

        // Customer 1: Registered buyer
        final ResponseEntity<String> cust1Resp = postJson("/api/customers", """
                {
                    "name": "Alpha Corp",
                    "phoneNumber": "+923001112233",
                    "ntn": "2345678-9",
                    "strn": "3277876111111",
                    "salesTaxRegistrationStatus": "REGISTERED",
                    "buyerType": "BUSINESS",
                    "isWithholdingAgent": false
                }
                """, owner.token());
        assertThat(cust1Resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        final UUID regCustId = UUID.fromString(JsonPath.read(cust1Resp.getBody(), "$.id"));

        // Customer 2: Unregistered buyer (triggers Section 3(1A) 4% Further Tax)
        final ResponseEntity<String> cust2Resp = postJson("/api/customers", """
                {
                    "name": "Beta Retail",
                    "phoneNumber": "+923004445566",
                    "cnic": "3520112345671",
                    "salesTaxRegistrationStatus": "UNREGISTERED",
                    "buyerType": "BUSINESS",
                    "isWithholdingAgent": false
                }
                """, owner.token());
        assertThat(cust2Resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        final UUID unregCustId = UUID.fromString(JsonPath.read(cust2Resp.getBody(), "$.id"));

        // 1. Sale to registered customer: 2 x 100.00 = 200.00 taxable, 18% ST = 36.00, Further Tax = 0.00. Total = 236.00
        final String sale1Json = saleJson("DEBIT", regCustId, null, "COMPLETED", "1", "236.00", "236.00",
                item(prod, "2", "200.00"), payment("236.00", "CASH"));
        final UUID sale1Id = createSale(owner.token(), sale1Json);
        assertThat(sale1Id).isNotNull();

        // 2. Sale to unregistered customer: 1 x 100.00 = 100.00 taxable, 18% ST = 18.00, 4% FT = 4.00. Total = 122.00
        final String sale2Json = saleJson("DEBIT", unregCustId, null, "COMPLETED", "1", "122.00", "122.00",
                item(prod, "1", "100.00"), payment("122.00", "CASH"));
        final UUID sale2Id = createSale(owner.token(), sale2Json);
        assertThat(sale2Id).isNotNull();

        // 3. Export Annexure C as CSV
        final HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(owner.token());
        final ResponseEntity<byte[]> csvResp = restTemplate.exchange(
                "/api/reports/annexure-c?tax_period=" + TAX_PERIOD + "&format=CSV",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                byte[].class
        );

        assertThat(csvResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csvResp.getHeaders().getContentType().toString()).contains("text/csv");
        assertThat(csvResp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("attachment; filename=\"annexure-c-" + TAX_PERIOD + ".csv\"");

        final String csv = new String(csvResp.getBody());
        assertThat(csv).contains("Annexure C - Sales Tax Register");
        assertThat(csv).contains("Alpha Corp");
        assertThat(csv).contains("3277876111111");
        assertThat(csv).contains("Beta Retail");
        assertThat(csv).contains("Total Supplies to Registered Persons (Taxable Value),200.00");
        assertThat(csv).contains("Total Supplies to Registered Persons (Sales Tax),36.00");
        assertThat(csv).contains("Total Supplies to Unregistered Persons (Taxable Value),100.00");
        assertThat(csv).contains("Total Supplies to Unregistered Persons (Sales Tax),18.00");
        assertThat(csv).contains("Total Supplies to Unregistered Persons (Further Tax),4.00");
        assertThat(csv).contains("Total Output Sales Tax Payable,54.00");
        assertThat(csv).contains("Total Further Tax Payable (non-adjustable),4.00");

        // 4. Export Annexure C as PDF
        final ResponseEntity<byte[]> pdfResp = restTemplate.exchange(
                "/api/reports/annexure-c?tax_period=" + TAX_PERIOD + "&format=PDF",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                byte[].class
        );

        assertThat(pdfResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pdfResp.getHeaders().getContentType().toString()).contains("application/pdf");
        assertThat(pdfResp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("attachment; filename=\"annexure-c-" + TAX_PERIOD + ".pdf\"");
        final String pdfHeader = new String(pdfResp.getBody(), 0, 8);
        assertThat(pdfHeader).startsWith("%PDF-1.4");
    }

    @Test
    @DisplayName("UC 7a: Void Sale Generates Credit Note Reversals in Annexure C")
    void testAnnexureCVoidSaleReversal() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(false);
        final UUID prod = createProductWithStock(owner.token(), unit.getId(), "100");

        final String saleJson = simpleDebit(prod);
        final UUID saleId = createSale(owner.token(), saleJson);

        // Void the sale
        final ResponseEntity<String> voidResp = postJson(voidUrl(saleId), "{\"voidReason\":\"Customer returned goods\"}", owner.token());
        assertThat(voidResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Request Annexure C
        final HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(owner.token());
        final ResponseEntity<byte[]> csvResp = restTemplate.exchange(
                "/api/reports/annexure-c?tax_period=" + TAX_PERIOD + "&format=CSV",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                byte[].class
        );

        assertThat(csvResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        final String csv = new String(csvResp.getBody());
        assertThat(csv).contains("Credit Note");
        // Output tax net should be 0.00 after void reversal
        assertThat(csv).contains("Total Output Sales Tax Payable,0.00");
    }

    @Test
    @DisplayName("UC 7b: FBR Annexure A (Purchase Register) Admissible vs Inadmissible Grouping")
    void testAnnexureAPurchaseRegister() {
        final StoreOwner owner = createStore();
        final Store store = storeRepository.findById(owner.storeId()).orElseThrow();

        // 1. Record Admissible purchase from registered supplier
        taxLedgerService.recordInputTax(
                store, TAX_PERIOD, TaxLedgerTransactionType.PURCHASE, UUID.randomUUID(), null,
                "SUPP-INV-101", PartyType.VENDOR, UUID.randomUUID(), "Habib Rice Mills",
                "1122334-4", "0302870400282", TaxRegistrationStatus.REGISTERED,
                "1006.30.10", new BigDecimal("18.0000"), new BigDecimal("100000.00"),
                new BigDecimal("18000.00"), true, false, null, OffsetDateTime.now(ZoneOffset.UTC)
        );

        // 2. Record Inadmissible purchase (Unregistered supplier under Section 8)
        taxLedgerService.recordInputTax(
                store, TAX_PERIOD, TaxLedgerTransactionType.PURCHASE, UUID.randomUUID(), null,
                "SUPP-INV-102", PartyType.VENDOR, UUID.randomUUID(), "Local Farm Trader",
                null, null, TaxRegistrationStatus.UNREGISTERED,
                "1006.30.10", new BigDecimal("18.0000"), new BigDecimal("50000.00"),
                new BigDecimal("9000.00"), false, true, "Unregistered supplier under Section 8(1)(l)",
                OffsetDateTime.now(ZoneOffset.UTC)
        );

        // 3. Record Inadmissible purchase (Section 73 cash payment > 50k violation)
        taxLedgerService.recordInputTax(
                store, TAX_PERIOD, TaxLedgerTransactionType.PURCHASE, UUID.randomUUID(), null,
                "SUPP-INV-103", PartyType.VENDOR, UUID.randomUUID(), "Lahore Packaging",
                "9988776-5", "3277876999999", TaxRegistrationStatus.REGISTERED,
                "4819.10.00", new BigDecimal("18.0000"), new BigDecimal("60000.00"),
                new BigDecimal("10800.00"), false, true, "Cash payment > 50,000 violates Section 73",
                OffsetDateTime.now(ZoneOffset.UTC)
        );

        // 4. Export Annexure A CSV
        final HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(owner.token());
        final ResponseEntity<byte[]> csvResp = restTemplate.exchange(
                "/api/reports/annexure-a?tax_period=" + TAX_PERIOD + "&format=CSV",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                byte[].class
        );

        assertThat(csvResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csvResp.getHeaders().getContentType().toString()).contains("text/csv");
        assertThat(csvResp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("attachment; filename=\"annexure-a-" + TAX_PERIOD + ".csv\"");

        final String csv = new String(csvResp.getBody());
        assertThat(csv).contains("Annexure A - Purchase Tax Register");
        assertThat(csv).contains("Habib Rice Mills");
        assertThat(csv).contains("Admissible");
        assertThat(csv).contains("Local Farm Trader");
        assertThat(csv).contains("Inadmissible");
        assertThat(csv).contains("Unregistered supplier under Section 8(1)(l)");
        assertThat(csv).contains("Cash payment > 50,000 violates Section 73");
        assertThat(csv).contains("Total Value of Purchases,210000.00");
        assertThat(csv).contains("Total Input Tax Paid,37800.00");
        assertThat(csv).contains("Total Admissible Input Tax,18000.00");
        assertThat(csv).contains("Total Inadmissible Input Tax,19800.00");

        // 5. Export Annexure A PDF
        final ResponseEntity<byte[]> pdfResp = restTemplate.exchange(
                "/api/reports/annexure-a?tax_period=" + TAX_PERIOD + "&format=PDF",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                byte[].class
        );

        assertThat(pdfResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pdfResp.getHeaders().getContentType().toString()).contains("application/pdf");
        assertThat(new String(pdfResp.getBody(), 0, 8)).startsWith("%PDF-1.4");
    }

    @Test
    @DisplayName("UC 7c: Monthly Sales Tax Return Summary & Reconciliation (Section 8B 90% Cap)")
    void testMonthlyTaxReturnSummaryEndpoint() {
        final StoreOwner owner = createStore();
        final Store store = storeRepository.findById(owner.storeId()).orElseThrow();
        store.setTaxpayerCategory(TaxpayerCategory.INDIVIDUAL);
        store.setStrn("1234567890123");
        storeRepository.saveAndFlush(store);

        // A = 180,000.00 Output Tax
        final TaxLedger out1 = new TaxLedger();
        out1.setStore(store);
        out1.setTaxPeriod(TAX_PERIOD);
        out1.setDirection(TaxLedgerDirection.OUTPUT);
        out1.setTransactionType(TaxLedgerTransactionType.SALE);
        out1.setDocumentId(UUID.randomUUID());
        out1.setInvoiceNumber("INV-A1");
        out1.setPartyType(PartyType.CUSTOMER);
        out1.setPartyRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        out1.setTaxType("SALES_TAX");
        out1.setTaxRate(new BigDecimal("18.0000"));
        out1.setTaxableBase(new BigDecimal("1000000.00"));
        out1.setTaxAmount(new BigDecimal("180000.00"));
        out1.setOccurredAt(OffsetDateTime.now(ZoneOffset.UTC));
        taxLedgerRepository.save(out1);

        // B = 170,000.00 Eligible Input Tax
        final TaxLedger in1 = new TaxLedger();
        in1.setStore(store);
        in1.setTaxPeriod(TAX_PERIOD);
        in1.setDirection(TaxLedgerDirection.INPUT);
        in1.setTransactionType(TaxLedgerTransactionType.PURCHASE);
        in1.setDocumentId(UUID.randomUUID());
        in1.setInvoiceNumber("PINV-B1");
        in1.setPartyType(PartyType.VENDOR);
        in1.setPartyRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        in1.setTaxType("SALES_TAX");
        in1.setTaxRate(new BigDecimal("18.0000"));
        in1.setTaxableBase(new BigDecimal("944444.44"));
        in1.setTaxAmount(new BigDecimal("170000.00"));
        in1.setIsRecoverable(true);
        in1.setIsInadmissible(false);
        in1.setOccurredAt(OffsetDateTime.now(ZoneOffset.UTC));
        taxLedgerRepository.save(in1);

        // E = 15,200.00 Further Tax (Section 3(1A))
        final TaxLedger ft = new TaxLedger();
        ft.setStore(store);
        ft.setTaxPeriod(TAX_PERIOD);
        ft.setDirection(TaxLedgerDirection.OUTPUT);
        ft.setTransactionType(TaxLedgerTransactionType.SALE);
        ft.setDocumentId(UUID.randomUUID());
        ft.setInvoiceNumber("INV-FT");
        ft.setPartyType(PartyType.CUSTOMER);
        ft.setPartyRegistrationStatus(TaxRegistrationStatus.UNREGISTERED);
        ft.setTaxType("FURTHER_TAX");
        ft.setTaxRate(new BigDecimal("4.0000"));
        ft.setTaxableBase(new BigDecimal("380000.00"));
        ft.setTaxAmount(new BigDecimal("15200.00"));
        ft.setOccurredAt(OffsetDateTime.now(ZoneOffset.UTC));
        taxLedgerRepository.save(ft);

        // F = 3,600.00 Sales Tax Withheld by Buyers (11th Schedule)
        final TaxLedger wht = new TaxLedger();
        wht.setStore(store);
        wht.setTaxPeriod(TAX_PERIOD);
        wht.setDirection(TaxLedgerDirection.OUTPUT);
        wht.setTransactionType(TaxLedgerTransactionType.SALE);
        wht.setDocumentId(UUID.randomUUID());
        wht.setInvoiceNumber("INV-WHT");
        wht.setPartyType(PartyType.CUSTOMER);
        wht.setPartyRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        wht.setTaxType("SALES_TAX_WITHHELD");
        wht.setTaxRate(new BigDecimal("3.6000"));
        wht.setTaxableBase(new BigDecimal("100000.00"));
        wht.setTaxAmount(new BigDecimal("3600.00"));
        wht.setOccurredAt(OffsetDateTime.now(ZoneOffset.UTC));
        taxLedgerRepository.save(wht);

        // GET /api/reports/tax-summary
        final HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(owner.token());
        final ResponseEntity<TaxSummaryDTO> resp = restTemplate.exchange(
                "/api/reports/tax-summary?tax_period=" + TAX_PERIOD,
                HttpMethod.GET,
                new HttpEntity<>(headers),
                TaxSummaryDTO.class
        );

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        final TaxSummaryDTO summary = resp.getBody();
        assertThat(summary).isNotNull();
        assertThat(summary.getTaxPeriod()).isEqualTo(TAX_PERIOD);
        assertThat(summary.getStoreStrn()).isEqualTo("1234567890123");
        assertThat(summary.getTaxpayerCategory()).isEqualTo("INDIVIDUAL");
        assertThat(summary.getTotalOutputTax()).isEqualByComparingTo("180000.00");
        assertThat(summary.getTotalEligibleInputTax()).isEqualByComparingTo("170000.00");
        assertThat(summary.getSection8bCapPercentage()).isEqualByComparingTo("90.00");
        assertThat(summary.getMaxAllowableInputTax()).isEqualByComparingTo("162000.00");
        assertThat(summary.getInputTaxCarriedForward()).isEqualByComparingTo("8000.00");
        assertThat(summary.getNetSalesTaxPayable()).isEqualByComparingTo("18000.00");
        assertThat(summary.getFurtherTaxPayable()).isEqualByComparingTo("15200.00");
        assertThat(summary.getSalesTaxWithheldByBuyers()).isEqualByComparingTo("3600.00");
        assertThat(summary.getNetPayableToFBR()).isEqualByComparingTo("29600.00");
    }

    @Test
    @DisplayName("UC 7d: Withholding Tax Statement (ALL, SALES_TAX, INCOME_TAX)")
    void testWithholdingTaxStatement() {
        final StoreOwner owner = createStore();
        final Store store = storeRepository.findById(owner.storeId()).orElseThrow();

        // 1. Sales Tax Withheld entry (11th Sched)
        final TaxLedger stw = new TaxLedger();
        stw.setStore(store);
        stw.setTaxPeriod(TAX_PERIOD);
        stw.setDirection(TaxLedgerDirection.OUTPUT);
        stw.setTransactionType(TaxLedgerTransactionType.SALE);
        stw.setDocumentId(UUID.randomUUID());
        stw.setInvoiceNumber("INV-STW-1");
        stw.setPartyType(PartyType.CUSTOMER);
        stw.setPartyName("Govt Department");
        stw.setPartyNtn("0000001-9");
        stw.setPartyRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        stw.setTaxType("SALES_TAX_WITHHELD");
        stw.setTaxRate(new BigDecimal("3.6000"));
        stw.setTaxableBase(new BigDecimal("100000.00"));
        stw.setTaxAmount(new BigDecimal("3600.00"));
        stw.setOccurredAt(OffsetDateTime.now(ZoneOffset.UTC));
        taxLedgerRepository.save(stw);

        // 2. Income Tax Withheld entry (Section 153)
        final TaxLedger itw = new TaxLedger();
        itw.setStore(store);
        itw.setTaxPeriod(TAX_PERIOD);
        itw.setDirection(TaxLedgerDirection.OUTPUT);
        itw.setTransactionType(TaxLedgerTransactionType.SALE);
        itw.setDocumentId(UUID.randomUUID());
        itw.setInvoiceNumber("INV-ITW-1");
        itw.setPartyType(PartyType.CUSTOMER);
        itw.setPartyName("Govt Department");
        itw.setPartyNtn("0000001-9");
        itw.setPartyRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        itw.setTaxType("INCOME_TAX_WITHHELD");
        itw.setTaxRate(new BigDecimal("5.0000"));
        itw.setTaxableBase(new BigDecimal("100000.00"));
        itw.setTaxAmount(new BigDecimal("5000.00"));
        itw.setOccurredAt(OffsetDateTime.now(ZoneOffset.UTC));
        taxLedgerRepository.save(itw);

        final HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(owner.token());

        // Scope: ALL
        final ResponseEntity<byte[]> allResp = restTemplate.exchange(
                "/api/reports/withholding-statement?tax_period=" + TAX_PERIOD + "&type=ALL&format=CSV",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                byte[].class
        );
        assertThat(allResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        final String allCsv = new String(allResp.getBody());
        assertThat(allCsv).contains("Sales Tax Withholding (11th Sched)");
        assertThat(allCsv).contains("Income Tax Withholding (Sec 153)");
        assertThat(allCsv).contains("Total Entries,2");
        assertThat(allCsv).contains("Total Sales Tax Withheld (11th Schedule),3600.00");
        assertThat(allCsv).contains("Total Income Tax Withheld (Section 153),5000.00");
        assertThat(allCsv).contains("Grand Total Withholding Tax,8600.00");

        // Scope: SALES_TAX only
        final ResponseEntity<byte[]> stResp = restTemplate.exchange(
                "/api/reports/withholding-statement?tax_period=" + TAX_PERIOD + "&type=SALES_TAX&format=CSV",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                byte[].class
        );
        assertThat(stResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        final String stCsv = new String(stResp.getBody());
        assertThat(stCsv).contains("Sales Tax Withholding (11th Sched)");
        assertThat(stCsv).doesNotContain("Income Tax Withholding (Sec 153)");
        assertThat(stCsv).contains("Total Entries,1");

        // Scope: INCOME_TAX only
        final ResponseEntity<byte[]> itResp = restTemplate.exchange(
                "/api/reports/withholding-statement?tax_period=" + TAX_PERIOD + "&type=INCOME_TAX&format=CSV",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                byte[].class
        );
        assertThat(itResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        final String itCsv = new String(itResp.getBody());
        assertThat(itCsv).doesNotContain("Sales Tax Withholding (11th Sched)");
        assertThat(itCsv).contains("Income Tax Withholding (Sec 153)");
        assertThat(itCsv).contains("Total Entries,1");

        // Format: PDF
        final ResponseEntity<byte[]> pdfResp = restTemplate.exchange(
                "/api/reports/withholding-statement?tax_period=" + TAX_PERIOD + "&format=PDF",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                byte[].class
        );
        assertThat(pdfResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pdfResp.getHeaders().getContentType().toString()).contains("application/pdf");
        assertThat(new String(pdfResp.getBody(), 0, 8)).startsWith("%PDF-1.4");
    }

    @Test
    @DisplayName("Validation and Edge Cases: Bad Formats, Empty Periods")
    void testValidationAndEdgeCases() {
        final StoreOwner owner = createStore();
        final HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(owner.token());

        // 1. Invalid tax_period
        final ResponseEntity<String> badPeriod = restTemplate.exchange(
                "/api/reports/annexure-c?tax_period=2026-13&format=CSV",
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(badPeriod.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // 2. Invalid format
        final ResponseEntity<String> badFormat = restTemplate.exchange(
                "/api/reports/annexure-c?tax_period=" + TAX_PERIOD + "&format=XML",
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(badFormat.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // 3. Invalid WHT type
        final ResponseEntity<String> badType = restTemplate.exchange(
                "/api/reports/withholding-statement?tax_period=" + TAX_PERIOD + "&type=INVALID&format=CSV",
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(badType.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // 4. Empty tax period returns 200 OK with empty table and 0.00 totals
        final ResponseEntity<byte[]> emptyResp = restTemplate.exchange(
                "/api/reports/annexure-c?tax_period=2099-01&format=CSV",
                HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
        assertThat(emptyResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        final String emptyCsv = new String(emptyResp.getBody());
        assertThat(emptyCsv).contains("Total Output Sales Tax Payable,0.00");
    }
}
