package com.sastapos.sasta_pos.sync;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.fbr.FbrDocumentState;
import com.sastapos.sasta_pos.fbr.FbrEligibility;
import com.sastapos.sasta_pos.fbr.FbrJobStatus;
import com.sastapos.sasta_pos.fbr.FbrJobTrigger;
import com.sastapos.sasta_pos.product.support.ProductApiTestBase;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "spring.datasource.hikari.connection-init-sql=SET TIME ZONE 'Asia/Karachi'")
class SyncFbrUploadApiTests extends ProductApiTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    private static String op(final String table, final String operation, final UUID id, final String data) {
        return "{\"table\":\"%s\",\"op\":\"%s\",\"id\":\"%s\"%s}".formatted(table, operation, id,
                data == null ? "" : ",\"data\":" + data);
    }

    private ResponseEntity<String> upload(final String token, final List<String> operations) {
        return postJson("/api/sync/upload", "{\"operations\":[" + String.join(",", operations) + "]}", token);
    }

    private static void assertAccepted(final ResponseEntity<String> response, final int count) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) JsonPath.read(response.getBody(), "$.rejected")).isEmpty();
        assertThat((int) JsonPath.read(response.getBody(), "$.applied")).isEqualTo(count);
    }

    private static String sha256(final String text) {
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (final Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** Sales-tax profile; a REGISTERED store is also activated with FBR and reporting on. */
    private void updateStoreTaxProfile(final UUID storeId, final String status, final String strn) {
        final boolean registered = "REGISTERED".equals(status);
        jdbc.update(
                """
                UPDATE stores SET sales_tax_registration_status = ?, strn = ?, seller_province_code = 'PB',
                    fbr_registered = ?, fbr_reporting_enabled = ? WHERE id = ?""",
                status, strn, registered, registered, storeId);
    }

    @Test
    @DisplayName("Phase 5: Atomic upload envelope maps intent to canonical document and enqueues exactly one initial job")
    void testAtomicUploadWithEligibleIntentEnqueuesSubmissionJob() {
        final StoreOwner owner = createStore();
        updateStoreTaxProfile(owner.storeId(), "REGISTERED", "1234567890123");

        final UUID user = jdbc.queryForObject("SELECT id FROM users WHERE store_id = ?", UUID.class, owner.storeId());
        final UUID customer = UUID.randomUUID();
        final UUID product = UUID.randomUUID();
        final UUID unit = seedUnit(true).getId();

        // 1. Seed customer and product
        assertAccepted(upload(owner.token(), List.of(
                op("customers", "PUT", customer, "{\"name\":\"FBR Buyer\"}"),
                op("products", "PUT", product, """
                        {"name":"Wheat Flour 10kg","pct_code":"1101.00.10","unit_price":"1000.00","stock_quantity":"50.00",
                        "units_of_measure_id":"%s"}""".formatted(unit)))), 2);

        // 2. Prepare atomic business transaction + reporting intent
        final UUID saleId = UUID.randomUUID();
        final UUID itemId = UUID.randomUUID();
        final UUID intentId = UUID.randomUUID();
        final UUID businessOpId = UUID.randomUUID();

        final String sourceSnapshot = """
                {"invoiceNumber":"INV-5001","invoiceDate":"2026-11-02","soldAt":"2026-11-02T10:00:00Z","currency":"PKR",
                "seller":{"name":"Test Store","ntn":"1234567-8","strn":"1234567890123","province":"PB"},
                "buyer":{"name":"FBR Buyer","registrationType":"UNREGISTERED","province":"PB"},
                "items":[{"productId":"%s","productName":"Wheat Flour 10kg","pctCode":"1101.00.10","quantity":"1.00","unitPrice":"1000.00","taxRate":"0.1800","taxableAmount":"1000.00","lineTotal":"1180.00"}],
                "totals":{"subtotal":"1000.00","discount":"0.00","taxable":"1000.00","tax":"180.00","total":"1180.00","paid":"1180.00","remaining":"0.00"}}"""
                .formatted(product);
        final String hash = sha256(sourceSnapshot);

        final String postingConfig = """
                {"storeRegistrationStatus":"REGISTERED","strn":"1234567890123","sellerProvince":"PB","taxpayerCategory":"COMPANY","taxPricingMode":"TAX_EXCLUSIVE","environment":"SANDBOX","reportingEnabled":true}""";

        // Upload atomic batch: sales, sale_items, fbr_reporting_intents
        final ResponseEntity<String> response = upload(owner.token(), List.of(
                op("sales", "PUT", saleId, """
                        {"invoice_number":"INV-5001","sale_type":"DEBIT","subtotal":"1000.00","discount_amount":"0.00",
                        "taxable_amount":"1000.00","tax_amount":"180.00","total_amount":"1180.00","currency_code":"PKR",
                        "sold_at":"2026-11-02T10:00:00Z","status":"COMPLETED","total_paid":"1180.00","remaining":"0.00",
                        "customer_id":"%s","user_id":"%s","store_id":"%s"}"""
                        .formatted(customer, user, owner.storeId())),
                op("sale_items", "PUT", itemId, """
                        {"product_name":"Wheat Flour 10kg","sku":null,"quantity":"1.00","unit_price":"1000.00","tax_rate":"0.1800",
                        "taxable_amount":"1000.00","line_total":"1180.00","sale_id":"%s","product_id":"%s"}"""
                        .formatted(saleId, product)),
                op("fbr_reporting_intents", "PUT", intentId, """
                        {"source_kind":"SALE","sale_id":"%s","origin_terminal_id":"POS-01","original_actor_id":"%s",
                        "business_operation_id":"%s","source_snapshot_json":%s,"source_hash":"%s",
                        "posting_config_json":%s,"taxpayer_identity":"1234567-8","environment":"SANDBOX",
                        "eligibility_proposal":"REPORTABLE","reporting_enabled":true}"""
                        .formatted(saleId, user, businessOpId, quoteJson(sourceSnapshot), hash, quoteJson(postingConfig)))));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<String> rejected = JsonPath.read(response.getBody(), "$.rejected[*].reason");
        assertThat(rejected).isEmpty();
        final int applied = JsonPath.read(response.getBody(), "$.applied");
        assertThat(applied).isEqualTo(3);

        // 3. Verify intent is persisted in fbr_reporting_intents
        final Map<String, Object> intentRow = jdbc.queryForMap(
                "SELECT * FROM fbr_reporting_intents WHERE id = ?", intentId);
        assertThat(intentRow.get("source_kind")).isEqualTo("SALE");
        assertThat(intentRow.get("source_hash")).isEqualTo(hash);

        // 4. Verify canonical document created in fbr_documents
        final Map<String, Object> docRow = jdbc.queryForMap(
                "SELECT * FROM fbr_documents WHERE intent_id = ?", intentId);
        assertThat(docRow.get("contract_profile")).isEqualTo("FBR_DI_V1_12");
        assertThat(docRow.get("eligibility")).isEqualTo(FbrEligibility.REPORTABLE.name());
        assertThat(docRow.get("state")).isEqualTo(FbrDocumentState.READY.name());
        assertThat(docRow.get("sale_id")).isEqualTo(saleId);

        // 5. Verify exactly one initial submission job is enqueued in fbr_submission_jobs
        final List<Map<String, Object>> jobs = jdbc.queryForList(
                "SELECT * FROM fbr_submission_jobs WHERE initial_intent_id = ?", intentId);
        assertThat(jobs).hasSize(1);
        final Map<String, Object> job = jobs.get(0);
        assertThat(job.get("status")).isEqualTo(FbrJobStatus.PENDING.name());
        assertThat(job.get("trigger")).isEqualTo(FbrJobTrigger.INITIAL.name());
        assertThat(job.get("document_id")).isEqualTo(docRow.get("id"));
        assertThat(job.get("expected_state")).isEqualTo(FbrDocumentState.READY.name());
    }

    @Test
    @DisplayName("Phase 5: Duplicate sync upload is idempotent and creates no duplicate documents or jobs")
    void testDuplicateUploadIsIdempotentAndDoesNotMultiplyJobs() {
        final StoreOwner owner = createStore();
        updateStoreTaxProfile(owner.storeId(), "REGISTERED", "1234567890123");

        final UUID user = jdbc.queryForObject("SELECT id FROM users WHERE store_id = ?", UUID.class, owner.storeId());
        final UUID saleId = UUID.randomUUID();
        final UUID intentId = UUID.randomUUID();
        final UUID businessOpId = UUID.randomUUID();

        final String sourceSnapshot = """
                {"invoiceNumber":"INV-6001","invoiceDate":"2026-11-02","soldAt":"2026-11-02T10:00:00Z","currency":"PKR",
                "seller":{"name":"Store","ntn":"1234567-8","strn":"1234567890123","province":"PB"},
                "buyer":{"name":"Walk-in","registrationType":"UNREGISTERED","province":"PB"},
                "items":[{"productId":"%s","productName":"Item","pctCode":"1234.56.78","quantity":"1.00","unitPrice":"100.00","taxRate":"0.00","taxableAmount":"100.00","lineTotal":"100.00"}],
                "totals":{"subtotal":"100.00","discount":"0.00","taxable":"100.00","tax":"0.00","total":"100.00","paid":"100.00","remaining":"0.00"}}"""
                .formatted(UUID.randomUUID());
        final String hash = sha256(sourceSnapshot);
        final String postingConfig = """
                {"storeRegistrationStatus":"REGISTERED","strn":"1234567890123","sellerProvince":"PB","reportingEnabled":true}""";

        final List<String> batch = List.of(
                op("sales", "PUT", saleId, """
                        {"invoice_number":"INV-6001","sale_type":"DEBIT","subtotal":"100.00","discount_amount":"0.00",
                        "taxable_amount":"100.00","tax_amount":"0.00","total_amount":"100.00","currency_code":"PKR",
                        "sold_at":"2026-11-02T10:00:00Z","status":"COMPLETED","total_paid":"100.00","remaining":"0.00",
                        "user_id":"%s","store_id":"%s"}"""
                        .formatted(user, owner.storeId())),
                op("fbr_reporting_intents", "PUT", intentId, """
                        {"source_kind":"SALE","sale_id":"%s","origin_terminal_id":"POS-01","original_actor_id":"%s",
                        "business_operation_id":"%s","source_snapshot_json":%s,"source_hash":"%s",
                        "posting_config_json":%s,"taxpayer_identity":"1234567-8","environment":"SANDBOX",
                        "reporting_enabled":1}"""
                        .formatted(saleId, user, businessOpId, quoteJson(sourceSnapshot), hash, quoteJson(postingConfig))));

        // First upload
        final ResponseEntity<String> response1 = upload(owner.token(), batch);
        assertThat(response1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) JsonPath.read(response1.getBody(), "$.rejected")).isEmpty();

        // Duplicate upload (e.g. retransmission due to lost ACK)
        final ResponseEntity<String> response2 = upload(owner.token(), batch);
        assertThat(response2.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) JsonPath.read(response2.getBody(), "$.rejected")).isEmpty();

        // Verify counts remain exactly 1
        final int docCount = jdbc.queryForObject(
                "SELECT count(*) FROM fbr_documents WHERE intent_id = ?", Integer.class, intentId);
        assertThat(docCount).isEqualTo(1);

        final int jobCount = jdbc.queryForObject(
                "SELECT count(*) FROM fbr_submission_jobs WHERE initial_intent_id = ?", Integer.class, intentId);
        assertThat(jobCount).isEqualTo(1);
    }

    @Test
    @DisplayName("Phase 5: Unregistered store maps to NOT_REGISTERED with zero submission jobs enqueued")
    void testUnregisteredStoreCreatesDocumentWithNotRegisteredAndZeroJobs() {
        final StoreOwner owner = createStore();
        updateStoreTaxProfile(owner.storeId(), "UNREGISTERED", null);

        final UUID user = jdbc.queryForObject("SELECT id FROM users WHERE store_id = ?", UUID.class, owner.storeId());
        final UUID saleId = UUID.randomUUID();
        final UUID intentId = UUID.randomUUID();
        final UUID businessOpId = UUID.randomUUID();

        final String sourceSnapshot = """
                {"invoiceNumber":"INV-7001","invoiceDate":"2026-11-02","soldAt":"2026-11-02T10:00:00Z","currency":"PKR",
                "seller":{"name":"Unregistered Shop","ntn":"7654321-0","strn":null,"province":"PB"},
                "buyer":{"name":"Walk-in","registrationType":"UNREGISTERED","province":"PB"},
                "items":[{"productId":"%s","productName":"Item","pctCode":"1234.56.78","quantity":"1.00","unitPrice":"50.00","taxRate":"0.00","taxableAmount":"50.00","lineTotal":"50.00"}],
                "totals":{"subtotal":"50.00","discount":"0.00","taxable":"50.00","tax":"0.00","total":"50.00","paid":"50.00","remaining":"0.00"}}"""
                .formatted(UUID.randomUUID());
        final String hash = sha256(sourceSnapshot);
        final String postingConfig = """
                {"storeRegistrationStatus":"UNREGISTERED","strn":null,"sellerProvince":"PB","reportingEnabled":false}""";

        final ResponseEntity<String> response = upload(owner.token(), List.of(
                op("sales", "PUT", saleId, """
                        {"invoice_number":"INV-7001","sale_type":"DEBIT","subtotal":"50.00","discount_amount":"0.00",
                        "taxable_amount":"50.00","tax_amount":"0.00","total_amount":"50.00","currency_code":"PKR",
                        "sold_at":"2026-11-02T10:00:00Z","status":"COMPLETED","total_paid":"50.00","remaining":"0.00",
                        "user_id":"%s","store_id":"%s"}"""
                        .formatted(user, owner.storeId())),
                op("fbr_reporting_intents", "PUT", intentId, """
                        {"source_kind":"SALE","sale_id":"%s","origin_terminal_id":"POS-01","original_actor_id":"%s",
                        "business_operation_id":"%s","source_snapshot_json":%s,"source_hash":"%s",
                        "posting_config_json":%s,"taxpayer_identity":"7654321-0","environment":"SANDBOX",
                        "eligibility_proposal":"NOT_REGISTERED"}"""
                        .formatted(saleId, user, businessOpId, quoteJson(sourceSnapshot), hash, quoteJson(postingConfig)))));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) JsonPath.read(response.getBody(), "$.rejected")).isEmpty();

        // Canonical document must have NOT_REGISTERED status
        final Map<String, Object> docRow = jdbc.queryForMap(
                "SELECT * FROM fbr_documents WHERE intent_id = ?", intentId);
        assertThat(docRow.get("eligibility")).isEqualTo(FbrEligibility.NOT_REGISTERED.name());
        assertThat(docRow.get("state")).isEqualTo(FbrDocumentState.NOT_REGISTERED.name());

        // Zero jobs enqueued
        final int jobCount = jdbc.queryForObject(
                "SELECT count(*) FROM fbr_submission_jobs WHERE initial_intent_id = ?", Integer.class, intentId);
        assertThat(jobCount).isZero();
    }

    @Test
    @DisplayName("Phase 5: Missing statutory classification marks document as NEEDS_ATTENTION and enqueues zero jobs")
    void testMissingFiscalMetadataCreatesDocumentWithNeedsAttentionAndZeroJobs() {
        final StoreOwner owner = createStore();
        updateStoreTaxProfile(owner.storeId(), "REGISTERED", "1234567890123");

        final UUID user = jdbc.queryForObject("SELECT id FROM users WHERE store_id = ?", UUID.class, owner.storeId());
        final UUID saleId = UUID.randomUUID();
        final UUID intentId = UUID.randomUUID();
        final UUID businessOpId = UUID.randomUUID();

        // Source snapshot missing pctCode on item
        final String sourceSnapshot = """
                {"invoiceNumber":"INV-8001","invoiceDate":"2026-11-02","soldAt":"2026-11-02T10:00:00Z","currency":"PKR",
                "seller":{"name":"Store","ntn":"1234567-8","strn":"1234567890123","province":"PB"},
                "buyer":{"name":"Walk-in","registrationType":"UNREGISTERED","province":"PB"},
                "items":[{"productId":"%s","productName":"Unmapped Item","pctCode":null,"quantity":"1.00","unitPrice":"200.00","taxRate":"0.1800","taxableAmount":"200.00","lineTotal":"236.00"}],
                "totals":{"subtotal":"200.00","discount":"0.00","taxable":"200.00","tax":"36.00","total":"236.00","paid":"236.00","remaining":"0.00"}}"""
                .formatted(UUID.randomUUID());
        final String hash = sha256(sourceSnapshot);
        final String postingConfig = """
                {"storeRegistrationStatus":"REGISTERED","strn":"1234567890123","sellerProvince":"PB","reportingEnabled":true}""";

        final ResponseEntity<String> response = upload(owner.token(), List.of(
                op("sales", "PUT", saleId, """
                        {"invoice_number":"INV-8001","sale_type":"DEBIT","subtotal":"200.00","discount_amount":"0.00",
                        "taxable_amount":"200.00","tax_amount":"36.00","total_amount":"236.00","currency_code":"PKR",
                        "sold_at":"2026-11-02T10:00:00Z","status":"COMPLETED","total_paid":"236.00","remaining":"0.00",
                        "user_id":"%s","store_id":"%s"}"""
                        .formatted(user, owner.storeId())),
                op("fbr_reporting_intents", "PUT", intentId, """
                        {"source_kind":"SALE","sale_id":"%s","origin_terminal_id":"POS-01","original_actor_id":"%s",
                        "business_operation_id":"%s","source_snapshot_json":%s,"source_hash":"%s",
                        "posting_config_json":%s,"taxpayer_identity":"1234567-8","environment":"SANDBOX",
                        "eligibility_proposal":"REPORTABLE","reporting_enabled":true}"""
                        .formatted(saleId, user, businessOpId, quoteJson(sourceSnapshot), hash, quoteJson(postingConfig)))));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) JsonPath.read(response.getBody(), "$.rejected")).isEmpty();

        final Map<String, Object> docRow = jdbc.queryForMap(
                "SELECT * FROM fbr_documents WHERE intent_id = ?", intentId);
        assertThat(docRow.get("eligibility")).isEqualTo(FbrEligibility.REPORTABLE.name());
        assertThat(docRow.get("state")).isEqualTo(FbrDocumentState.NEEDS_ATTENTION.name());

        final int jobCount = jdbc.queryForObject(
                "SELECT count(*) FROM fbr_submission_jobs WHERE initial_intent_id = ?", Integer.class, intentId);
        assertThat(jobCount).isZero();
    }

    @Test
    @DisplayName("Phase 5: Conflicting intent payload with same ID is rejected")
    void testConflictingIntentPayloadRejected() {
        final StoreOwner owner = createStore();
        updateStoreTaxProfile(owner.storeId(), "REGISTERED", "1234567890123");

        final UUID user = jdbc.queryForObject("SELECT id FROM users WHERE store_id = ?", UUID.class, owner.storeId());
        final UUID saleId = UUID.randomUUID();
        final UUID intentId = UUID.randomUUID();
        final UUID businessOpId = UUID.randomUUID();

        final String snapshot1 = """
                {"invoiceNumber":"INV-9001","items":[{"quantity":"1.00","pctCode":"1234.56.78"}]}""";
        final String hash1 = sha256(snapshot1);

        // Upload sale + initial intent
        assertAccepted(upload(owner.token(), List.of(
                op("sales", "PUT", saleId, """
                        {"invoice_number":"INV-9001","sale_type":"DEBIT","subtotal":"100.00","discount_amount":"0.00",
                        "taxable_amount":"100.00","tax_amount":"0.00","total_amount":"100.00","currency_code":"PKR",
                        "sold_at":"2026-11-02T10:00:00Z","status":"COMPLETED","total_paid":"100.00","remaining":"0.00",
                        "user_id":"%s","store_id":"%s"}"""
                        .formatted(user, owner.storeId())),
                op("fbr_reporting_intents", "PUT", intentId, """
                        {"source_kind":"SALE","sale_id":"%s","origin_terminal_id":"POS-01","original_actor_id":"%s",
                        "business_operation_id":"%s","source_snapshot_json":%s,"source_hash":"%s",
                        "posting_config_json":"{}","taxpayer_identity":"1234567-8","environment":"SANDBOX"}"""
                        .formatted(saleId, user, businessOpId, quoteJson(snapshot1), hash1)))), 2);

        // Attempt to upload modified intent with same intent ID but different content/hash
        final String snapshot2 = """
                {"invoiceNumber":"INV-9001","items":[{"quantity":"2.00","pctCode":"1234.56.78"}]}""";
        final String hash2 = sha256(snapshot2);

        final ResponseEntity<String> response = upload(owner.token(), List.of(
                op("fbr_reporting_intents", "PUT", intentId, """
                        {"source_kind":"SALE","sale_id":"%s","origin_terminal_id":"POS-01","original_actor_id":"%s",
                        "business_operation_id":"%s","source_snapshot_json":%s,"source_hash":"%s",
                        "posting_config_json":"{}","taxpayer_identity":"1234567-8","environment":"SANDBOX"}"""
                        .formatted(saleId, user, businessOpId, quoteJson(snapshot2), hash2))));

        // Second upload with conflicting payload must be rejected
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<String> rejected = JsonPath.read(response.getBody(), "$.rejected[*].reason");
        assertThat(rejected).isNotEmpty();
    }

    // ---------------------------------------------------------------------------------------------
    // Phase 1: reporting_enabled snapshot decides what is ever sent to FBR
    // ---------------------------------------------------------------------------------------------

    private record UploadedIntent(UUID saleId, UUID intentId, ResponseEntity<String> response) {
    }

    private UploadedIntent uploadSaleWithIntent(final StoreOwner owner, final String invoiceNumber,
            final String intentExtras) {
        final UUID user = jdbc.queryForObject("SELECT id FROM users WHERE store_id = ?", UUID.class, owner.storeId());
        final UUID saleId = UUID.randomUUID();
        final UUID intentId = UUID.randomUUID();
        final String sourceSnapshot = """
                {"invoiceNumber":"%s","invoiceDate":"2026-11-02","soldAt":"2026-11-02T10:00:00Z","currency":"PKR",
                "seller":{"name":"Store","ntn":"1234567-8","province":"PB"},
                "buyer":{"name":"Walk-in Customer","registrationType":"UNREGISTERED","province":"PB"},
                "items":[{"productName":"Item","pctCode":"1234.56.78","quantity":"1.00","uoM":"Pieces",
                "salesTaxRate":"0.1800","taxableAmount":"100.00","salesTaxAmount":"18.00","lineTotal":"118.00"}]}"""
                .formatted(invoiceNumber);
        final ResponseEntity<String> response = upload(owner.token(), List.of(
                op("sales", "PUT", saleId, """
                        {"invoice_number":"%s","sale_type":"DEBIT","subtotal":"100.00","discount_amount":"0.00",
                        "taxable_amount":"100.00","tax_amount":"18.00","total_amount":"118.00","currency_code":"PKR",
                        "sold_at":"2026-11-02T10:00:00Z","status":"COMPLETED","total_paid":"118.00","remaining":"0.00",
                        "user_id":"%s","store_id":"%s"}"""
                        .formatted(invoiceNumber, user, owner.storeId())),
                op("fbr_reporting_intents", "PUT", intentId, """
                        {"source_kind":"SALE","sale_id":"%s","origin_terminal_id":"POS-01","original_actor_id":"%s",
                        "business_operation_id":"%s","source_snapshot_json":%s,"source_hash":"%s",
                        "snapshot_schema_version":2,"posting_config_json":"{}"%s}"""
                        .formatted(saleId, user, UUID.randomUUID(), quoteJson(sourceSnapshot), sha256(sourceSnapshot),
                                intentExtras))));
        return new UploadedIntent(saleId, intentId, response);
    }

    private int jobsFor(final UUID intentId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM fbr_submission_jobs WHERE initial_intent_id = ?", Integer.class, intentId);
    }

    @Test
    @DisplayName("Phase 1: a sale made while reporting was paused is stored with reporting_enabled=false, never queued")
    void pausedSaleIsRecordedButNeverQueued() {
        final StoreOwner owner = createStore();
        updateStoreTaxProfile(owner.storeId(), "REGISTERED", "1234567890123");

        final UploadedIntent uploaded = uploadSaleWithIntent(owner, "INV-P1-001",
                ",\"taxpayer_identity\":\"1234567-8\",\"environment\":\"SANDBOX\",\"reporting_enabled\":0");
        assertAccepted(uploaded.response(), 2);

        assertThat(jdbc.queryForObject("SELECT reporting_enabled FROM fbr_reporting_intents WHERE id = ?",
                Boolean.class, uploaded.intentId())).isFalse();
        final Map<String, Object> doc = jdbc.queryForMap(
                "SELECT eligibility, state FROM fbr_documents WHERE intent_id = ?", uploaded.intentId());
        assertThat(doc.get("eligibility")).isEqualTo(FbrEligibility.REPORTING_OFF.name());
        assertThat(doc.get("state")).isEqualTo(FbrDocumentState.REPORTING_OFF.name());
        assertThat(jobsFor(uploaded.intentId())).isZero();
    }

    @Test
    @DisplayName("Phase 1: a sale with reporting_enabled=true on an FBR-registered store gets exactly one job")
    void reportedSaleIsQueuedOnce() {
        final StoreOwner owner = createStore();
        updateStoreTaxProfile(owner.storeId(), "REGISTERED", "1234567890123");

        final UploadedIntent uploaded = uploadSaleWithIntent(owner, "INV-P1-002",
                ",\"taxpayer_identity\":\"1234567-8\",\"environment\":\"PRODUCTION\",\"reporting_enabled\":1");
        assertAccepted(uploaded.response(), 2);

        final Map<String, Object> doc = jdbc.queryForMap(
                "SELECT state, environment FROM fbr_documents WHERE intent_id = ?", uploaded.intentId());
        assertThat(doc.get("state")).isEqualTo(FbrDocumentState.READY.name());
        assertThat(doc.get("environment")).isEqualTo("PRODUCTION");
        assertThat(jobsFor(uploaded.intentId())).isEqualTo(1);
    }

    @Test
    @DisplayName("Phase 1: sales-tax REGISTERED alone is not FBR registration; a device claim of reporting is ignored")
    void salesTaxRegisteredButNotActivatedIsNotReported() {
        final StoreOwner owner = createStore();
        jdbc.update("UPDATE stores SET sales_tax_registration_status = 'REGISTERED', strn = '1234567890123', "
                + "fbr_registered = false, fbr_reporting_enabled = false WHERE id = ?", owner.storeId());

        final UploadedIntent uploaded = uploadSaleWithIntent(owner, "INV-P1-003",
                ",\"taxpayer_identity\":\"1234567-8\",\"environment\":\"SANDBOX\",\"reporting_enabled\":1");
        assertAccepted(uploaded.response(), 2);

        assertThat(jdbc.queryForObject("SELECT state FROM fbr_documents WHERE intent_id = ?", String.class,
                uploaded.intentId())).isEqualTo(FbrDocumentState.NOT_REGISTERED.name());
        assertThat(jobsFor(uploaded.intentId())).isZero();
    }

    @Test
    @DisplayName("Phase 1: a store without NTN uploads its records with no taxpayer identity")
    void storeWithoutNtnUploadsWithoutTaxpayerIdentity() {
        final StoreOwner owner = createStore();
        jdbc.update("UPDATE stores SET ntn = NULL WHERE id = ?", owner.storeId());

        final UploadedIntent uploaded = uploadSaleWithIntent(owner, "INV-P1-004",
                ",\"taxpayer_identity\":null,\"reporting_enabled\":0");
        assertAccepted(uploaded.response(), 2);

        final Map<String, Object> intent = jdbc.queryForMap(
                "SELECT taxpayer_identity, reporting_enabled FROM fbr_reporting_intents WHERE id = ?",
                uploaded.intentId());
        assertThat(intent.get("taxpayer_identity")).isNull();
        assertThat(intent.get("reporting_enabled")).isEqualTo(false);
        assertThat(jobsFor(uploaded.intentId())).isZero();
    }

    @Test
    @DisplayName("Phase 1: reporting is on but the store NTN is missing -> NEEDS_ATTENTION, no job")
    void reportingWithoutTaxpayerIdentityNeedsAttention() {
        final StoreOwner owner = createStore();
        updateStoreTaxProfile(owner.storeId(), "REGISTERED", "1234567890123");

        final UploadedIntent uploaded = uploadSaleWithIntent(owner, "INV-P1-005", ",\"reporting_enabled\":true");
        assertAccepted(uploaded.response(), 2);

        final Map<String, Object> doc = jdbc.queryForMap(
                "SELECT state FROM fbr_documents WHERE intent_id = ?", uploaded.intentId());
        assertThat(doc.get("state")).isEqualTo(FbrDocumentState.NEEDS_ATTENTION.name());
        assertThat(jobsFor(uploaded.intentId())).isZero();
    }

    @Test
    @DisplayName("Phase 1: an unknown FBR environment is rejected")
    void unknownEnvironmentIsRejected() {
        final StoreOwner owner = createStore();
        updateStoreTaxProfile(owner.storeId(), "REGISTERED", "1234567890123");

        final UploadedIntent uploaded = uploadSaleWithIntent(owner, "INV-P1-006",
                ",\"taxpayer_identity\":\"1234567-8\",\"environment\":\"STAGING\",\"reporting_enabled\":1");

        assertThat(uploaded.response().getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<String> rejected = JsonPath.read(uploaded.response().getBody(), "$.rejected[*].reason");
        assertThat(rejected).isNotEmpty();
    }

    private static String quoteJson(final String json) {
        return "\"" + json.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "").replace("\r", "") + "\"";
    }

}
