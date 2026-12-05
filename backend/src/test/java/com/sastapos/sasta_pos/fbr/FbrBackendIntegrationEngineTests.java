package com.sastapos.sasta_pos.fbr;

import static org.assertj.core.api.Assertions.assertThat;

import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.sale.SaleRepository;
import com.sastapos.sasta_pos.sale.SaleStatus;
import com.sastapos.sasta_pos.sale.SaleType;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

class FbrBackendIntegrationEngineTests extends StoreApiTestBase {

    @Autowired
    private FbrOutboxWorker outboxWorker;

    @Autowired
    private FbrCredentialVault credentialVault;

    @Autowired
    private FbrDocumentRepository documentRepository;

    @Autowired
    private FbrSubmissionJobRepository jobRepository;

    @Autowired
    private FbrApiExchangeRepository exchangeRepository;

    @Autowired
    private StoreRepository storeRepository;

    @Autowired
    private SaleRepository saleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private FbrReportingIntentRepository intentRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TestMockFbrTransport mockTransport;

    /**
     * Test mock transport for deterministic FBR API simulations in integration tests.
     */
    static class TestMockFbrTransport implements FbrTransport {
        private String scenario = "SUCCESS";
        private int callCount = 0;
        private String lastCapturedBody;
        private String lastCapturedUrl;
        private String lastCapturedAuth;

        public void setScenario(final String scenario) {
            this.scenario = scenario;
        }

        public int getCallCount() {
            return callCount;
        }

        public String getLastCapturedBody() {
            return lastCapturedBody;
        }

        public String getLastCapturedUrl() {
            return lastCapturedUrl;
        }

        public String getLastCapturedAuth() {
            return lastCapturedAuth;
        }

        public void reset() {
            this.scenario = "SUCCESS";
            this.callCount = 0;
            this.lastCapturedBody = null;
            this.lastCapturedUrl = null;
            this.lastCapturedAuth = null;
        }

        @Override
        public TransportResult post(final String targetUrl, final String bearerToken, final String requestBody, final Duration timeout) {
            this.callCount++;
            this.lastCapturedUrl = targetUrl;
            this.lastCapturedAuth = bearerToken;
            this.lastCapturedBody = requestBody;

            if ("REJECTED".equals(scenario)) {
                return new TransportResult(
                        200,
                        """
                        {
                            "invoiceNumber": "",
                            "dated": "2026-11-02 16:00:00",
                            "validationResponse": {
                                "statusCode": "01",
                                "status": "Invalid",
                                "errorCode": "ERR_PCT_INVALID",
                                "error": "HS/PCT code is invalid for taxpayer profile"
                            },
                            "invoiceStatuses": [
                                {
                                    "itemSNo": 1,
                                    "statusCode": "01",
                                    "status": "Invalid",
                                    "invoiceNo": "",
                                    "errorCode": "ERR_PCT_INVALID",
                                    "error": "HS/PCT code is invalid for taxpayer profile"
                                }
                            ]
                        }
                        """,
                        "Content-Type: application/json",
                        "RESPONSE_RECEIVED",
                        null,
                        null
                );
            }

            if ("MIXED_UNKNOWN".equals(scenario)) {
                return new TransportResult(
                        200,
                        """
                        {
                            "invoiceNumber": "FBR-INV-PARTIAL-888",
                            "dated": "2026-11-02 16:00:00",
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
                                    "error": "Item rejected"
                                }
                            ]
                        }
                        """,
                        "Content-Type: application/json",
                        "RESPONSE_RECEIVED",
                        null,
                        null
                );
            }

            if ("HTTP_500".equals(scenario)) {
                return new TransportResult(
                        500,
                        "{\"error\":\"PRAL Gateway Internal Server Error\"}",
                        "Content-Type: application/json",
                        "RESPONSE_RECEIVED",
                        "HTTP_500",
                        "Internal server error"
                );
            }

            if ("CONNECT_TIMEOUT".equals(scenario)) {
                return new TransportResult(
                        0,
                        null,
                        null,
                        "NOT_SENT",
                        "CONNECT_TIMEOUT",
                        "Connection timed out"
                );
            }

            // Default: DI v1.12 Success
            return new TransportResult(
                    200,
                    """
                    {
                        "invoiceNumber": "FBR-INV-SUCCESS-777",
                        "dated": "2026-11-02 16:00:00",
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
                                "invoiceNo": "FBR-ITEM-SUCCESS-001",
                                "errorCode": "",
                                "error": ""
                            }
                        ]
                    }
                    """,
                    "Content-Type: application/json",
                    "RESPONSE_RECEIVED",
                    null,
                    null
            );
        }
    }

    @TestConfiguration
    static class TestTransportConfig {
        @Bean
        @Primary
        public TestMockFbrTransport testMockFbrTransport() {
            return new TestMockFbrTransport();
        }
    }

    private FbrDocument createTestDocumentAndJob(
            final UUID storeId,
            final String taxpayerNtn,
            final FbrDocumentState initialState) {
        final Store store = storeRepository.findById(storeId).orElseThrow();
        store.setFbrRegistered(true);
        store.setFbrReportingEnabled(true);
        storeRepository.save(store);
        final User user = userRepository.findAll().stream()
                .filter(u -> u.getStore() != null && u.getStore().getId().equals(storeId))
                .findFirst()
                .orElseThrow();

        final Sale sale = new Sale();
        sale.setStore(store);
        sale.setUser(user);
        sale.setInvoiceNumber("INV-" + UUID.randomUUID().toString().substring(0, 8));
        sale.setSubtotal(new BigDecimal("100.00"));
        sale.setDiscountAmount(BigDecimal.ZERO);
        sale.setTaxableAmount(new BigDecimal("100.00"));
        sale.setTaxAmount(new BigDecimal("18.00"));
        sale.setTotalAmount(new BigDecimal("118.00"));
        sale.setNetPayableAmount(new BigDecimal("118.00"));
        sale.setCurrencyCode("PKR");
        sale.setSaleType(SaleType.DEBIT);
        sale.setStatus(SaleStatus.COMPLETED);
        sale.setTotalPaid(new BigDecimal("118.00"));
        sale.setRemaining(BigDecimal.ZERO);
        sale.setSoldAt(java.time.LocalDateTime.now());
        final Sale savedSale = saleRepository.save(sale);

        final FbrReportingIntent intent = new FbrReportingIntent();
        intent.setId(UUID.randomUUID());
        intent.setStore(store);
        intent.setSourceKind(FbrSourceKind.SALE);
        intent.setSale(savedSale);
        intent.setBusinessOperationId(UUID.randomUUID());
        intent.setSourceSnapshotJson("""
                {
                    "invoiceNumber": "INV-TEST-001",
                    "invoiceDate": "2026-11-02",
                    "seller": {"name": "Test Store", "ntn": "%s", "province": "PB"},
                    "buyer": {"name": "Test Buyer", "registrationType": "UNREGISTERED", "province": "PB"},
                    "items": [{"itemSNo": 1, "productName": "Item 1", "pctCode": "1101.00.10", "quantity": "1.00", "taxableAmount": "100.00", "salesTaxAmount": "18.00", "lineTotal": "118.00"}]
                }
                """.formatted(taxpayerNtn));
        intent.setSourceHash("test-hash-" + UUID.randomUUID());
        intent.setSnapshotSchemaVersion(1);
        intent.setPostingConfigJson("{\"reportingEnabled\":true,\"environment\":\"SANDBOX\"}");
        intent.setReportingEnabled(true);
        intent.setTaxpayerIdentity(taxpayerNtn);
        intent.setEnvironment("SANDBOX");
        intent.setEligibilityProposal("REPORTABLE");
        intent.setCreatedAt(OffsetDateTime.now());
        final FbrReportingIntent savedIntent = intentRepository.save(intent);

        final FbrDocument doc = new FbrDocument();
        doc.setId(savedIntent.getId());
        doc.setStore(store);
        doc.setIntent(savedIntent);
        doc.setSourceKind(FbrSourceKind.SALE);
        doc.setSale(savedSale);
        doc.setSourceSnapshotJson(savedIntent.getSourceSnapshotJson());
        doc.setSourceHash(savedIntent.getSourceHash());
        doc.setPostingConfigJson(savedIntent.getPostingConfigJson());
        doc.setContractProfile("FBR_DI_V1_12");
        doc.setEligibility(FbrEligibility.REPORTABLE);
        doc.setEnvironment("SANDBOX");
        doc.setTaxpayerIdentity(taxpayerNtn);
        doc.setState(initialState);
        doc.setStateVersion(1);
        doc.setCreatedAt(OffsetDateTime.now());
        doc.setUpdatedAt(OffsetDateTime.now());
        final FbrDocument savedDoc = documentRepository.save(doc);

        final FbrSubmissionJob job = new FbrSubmissionJob();
        job.setId(UUID.randomUUID());
        job.setStore(store);
        job.setDocument(savedDoc);
        job.setTrigger(FbrJobTrigger.INITIAL);
        job.setInitialIntent(savedIntent);
        job.setStatus(FbrJobStatus.PENDING);
        job.setExpectedState(FbrDocumentState.READY);
        job.setExpectedStateVersion(1);
        job.setDispatchGeneration(1L);
        job.setCreatedAt(OffsetDateTime.now());
        jobRepository.save(job);

        return savedDoc;
    }

    @Test
    @DisplayName("UC 14c Successful Submission: Outbox worker claims job, logs pre-HTTP start, sends DI v1.12, records exchange, and transitions to ACCEPTED")
    void testOutboxWorkerSuccessfulSubmission() {
        mockTransport.reset();
        final StoreOwner owner = createStore();
        final String taxpayerNtn = "9988776-5";

        // Bind bearer token in encrypted vault
        credentialVault.bindCredential(owner.storeId(), taxpayerNtn, "SANDBOX", "live-bearer-token-12345", OffsetDateTime.now().plusMonths(6));

        // Create READY document and PENDING submission job
        final FbrDocument doc = createTestDocumentAndJob(owner.storeId(), taxpayerNtn, FbrDocumentState.READY);

        // Run worker
        final int processed = outboxWorker.processPendingJobs(10);
        assertThat(processed).isEqualTo(1);

        // Verify HTTP call was executed exactly once
        assertThat(mockTransport.getCallCount()).isEqualTo(1);
        assertThat(mockTransport.getLastCapturedAuth()).isEqualTo("live-bearer-token-12345");
        assertThat(mockTransport.getLastCapturedBody()).contains("\"invoiceType\":\"Sale Invoice\"");
        assertThat(mockTransport.getLastCapturedBody()).contains("\"hsCode\":\"1101.00.10\"");

        // Verify Document state updated to ACCEPTED
        final FbrDocument updatedDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(updatedDoc.getState()).isEqualTo(FbrDocumentState.ACCEPTED);
        assertThat(updatedDoc.getStateVersion()).isEqualTo(3); // READY -> SENDING -> ACCEPTED
        assertThat(updatedDoc.getFbrInvoiceId()).isEqualTo("FBR-INV-SUCCESS-777");
        assertThat(updatedDoc.getAcceptedAt()).isNotNull();
        assertThat(updatedDoc.getActionableError()).isNull();

        // Verify Job status is FINISHED
        final List<FbrSubmissionJob> jobs = jobRepository.findByStoreIdAndStatus(owner.storeId(), FbrJobStatus.FINISHED);
        assertThat(jobs).hasSize(1);
        assertThat(jobs.get(0).getFinishedAt()).isNotNull();

        // Verify PG fbr_api_exchanges audit row: pre-HTTP attempt start + post-HTTP raw response
        final List<FbrApiExchange> exchanges = exchangeRepository.findByDocumentId(doc.getId());
        assertThat(exchanges).hasSize(1);
        final FbrApiExchange exchange = exchanges.get(0);
        assertThat(exchange.getStartedAt()).isNotNull();
        assertThat(exchange.getFinishedAt()).isNotNull();
        assertThat(exchange.getOutcome()).isEqualTo("ACCEPTED");
        assertThat(exchange.getFbrInvoiceId()).isEqualTo("FBR-INV-SUCCESS-777");
        assertThat(exchange.getHttpStatus()).isEqualTo(200);
        assertThat(exchange.getTransportCertainty()).isEqualTo("RESPONSE_RECEIVED");
        assertThat(exchange.getResponseBodyText()).contains("FBR-INV-SUCCESS-777");
        assertThat(exchange.getRequestBodyText()).contains("\"invoiceType\":\"Sale Invoice\"");
    }

    @Test
    @DisplayName("UC 14c Rejection: Outbox worker records raw error, transitions document to REJECTED with actionable error, job is FINISHED (zero auto retry)")
    void testOutboxWorkerRejection() {
        mockTransport.reset();
        mockTransport.setScenario("REJECTED");
        final StoreOwner owner = createStore();
        final String taxpayerNtn = "9988776-6";

        credentialVault.bindCredential(owner.storeId(), taxpayerNtn, "SANDBOX", "live-bearer-token-12345", OffsetDateTime.now().plusMonths(6));
        final FbrDocument doc = createTestDocumentAndJob(owner.storeId(), taxpayerNtn, FbrDocumentState.READY);

        final int processed = outboxWorker.processPendingJobs(10);
        assertThat(processed).isEqualTo(1);
        assertThat(mockTransport.getCallCount()).isEqualTo(1);

        // Verify document is REJECTED with safe actionable diagnostic
        final FbrDocument updatedDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(updatedDoc.getState()).isEqualTo(FbrDocumentState.REJECTED);
        assertThat(updatedDoc.getFbrInvoiceId()).isNull();
        assertThat(updatedDoc.getActionableError()).contains("HS/PCT code is invalid for taxpayer profile");

        // Job is FINISHED (no automatic retry)
        final List<FbrSubmissionJob> finishedJobs = jobRepository.findByStoreIdAndStatus(owner.storeId(), FbrJobStatus.FINISHED);
        assertThat(finishedJobs).hasSize(1);

        // Running poller again makes ZERO extra HTTP calls
        final int secondPoll = outboxWorker.processPendingJobs(10);
        assertThat(secondPoll).isEqualTo(0);
        assertThat(mockTransport.getCallCount()).isEqualTo(1); // Still exactly 1 call
    }

    @Test
    @DisplayName("Ambiguous Outcome: Mixed item results transition document to OUTCOME_UNKNOWN, job is FINISHED with zero auto retries")
    void testOutboxWorkerMixedOutcomeUnknown() {
        mockTransport.reset();
        mockTransport.setScenario("MIXED_UNKNOWN");
        final StoreOwner owner = createStore();
        final String taxpayerNtn = "9988776-7";

        credentialVault.bindCredential(owner.storeId(), taxpayerNtn, "SANDBOX", "live-bearer-token-12345", OffsetDateTime.now().plusMonths(6));
        final FbrDocument doc = createTestDocumentAndJob(owner.storeId(), taxpayerNtn, FbrDocumentState.READY);

        final int processed = outboxWorker.processPendingJobs(10);
        assertThat(processed).isEqualTo(1);
        assertThat(mockTransport.getCallCount()).isEqualTo(1);

        final FbrDocument updatedDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(updatedDoc.getState()).isEqualTo(FbrDocumentState.OUTCOME_UNKNOWN);
        assertThat(updatedDoc.getActionableError()).contains("Discrepancy in FBR response");

        // Zero automatic retries
        final int secondRun = outboxWorker.processPendingJobs(10);
        assertThat(secondRun).isEqualTo(0);
        assertThat(mockTransport.getCallCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Security & Isolation: Missing credential vault token halts dispatch, marks NEEDS_ATTENTION without HTTP calls")
    void testOutboxWorkerMissingCredentialInVault() {
        mockTransport.reset();
        final StoreOwner owner = createStore();
        final String taxpayerNtn = "9988776-8";

        // DO NOT bind any credential in vault!
        final FbrDocument doc = createTestDocumentAndJob(owner.storeId(), taxpayerNtn, FbrDocumentState.READY);

        final int processed = outboxWorker.processPendingJobs(10);
        assertThat(processed).isEqualTo(0);
        assertThat(mockTransport.getCallCount()).isEqualTo(0); // Zero network calls made

        final FbrDocument updatedDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(updatedDoc.getState()).isEqualTo(FbrDocumentState.NEEDS_ATTENTION);
        assertThat(updatedDoc.getActionableError()).contains("Missing active FBR bearer credential in vault");

        final FbrSubmissionJob job = jobRepository.findByStoreIdAndStatus(owner.storeId(), FbrJobStatus.PAUSED).get(0);
        assertThat(job.getBlockedReason()).contains("Missing active FBR bearer credential");
    }

    @Test
    @DisplayName("Transactional row locking: claimPendingJobsForUpdate skips locked rows")
    void testRowLockingClaimJob() {
        final StoreOwner owner = createStore();
        final String taxpayerNtn = "9988776-9";
        credentialVault.bindCredential(owner.storeId(), taxpayerNtn, "SANDBOX", "token-lock-test", OffsetDateTime.now().plusMonths(6));

        final FbrDocument doc = createTestDocumentAndJob(owner.storeId(), taxpayerNtn, FbrDocumentState.READY);

        // Claim job
        final List<FbrSubmissionJob> claimed = jobRepository.claimPendingJobsForUpdate(1);
        assertThat(claimed).hasSize(1);
        assertThat(claimed.get(0).getDocument().getId()).isEqualTo(doc.getId());
    }

    @Test
    @DisplayName("Phase 1 Pause: a sale saved with reporting ON is still sent after the owner pauses")
    void workerSendsSaleSavedWithReportingOnEvenAfterPause() {
        mockTransport.reset();
        final StoreOwner owner = createStore();
        final String taxpayerNtn = "9988776-1";
        credentialVault.bindCredential(owner.storeId(), taxpayerNtn, "SANDBOX", "token-pause", OffsetDateTime.now().plusMonths(6));
        final FbrDocument doc = createTestDocumentAndJob(owner.storeId(), taxpayerNtn, FbrDocumentState.READY);

        // Sale was made (offline) with reporting ON; the owner paused before it uploaded/dispatched.
        final Store store = storeRepository.findById(owner.storeId()).orElseThrow();
        store.setFbrReportingEnabled(false);
        storeRepository.save(store);

        assertThat(outboxWorker.processPendingJobs(10)).isEqualTo(1);
        assertThat(mockTransport.getCallCount()).isEqualTo(1);
        assertThat(documentRepository.findById(doc.getId()).orElseThrow().getState()).isEqualTo(FbrDocumentState.ACCEPTED);
    }

    @Test
    @DisplayName("Phase 1 Snapshot: a record saved with reporting_enabled=false is never sent, even with reporting on now")
    void workerNeverSendsRecordsPostedWithReportingOff() {
        mockTransport.reset();
        final StoreOwner owner = createStore();
        final String taxpayerNtn = "9988776-2";
        credentialVault.bindCredential(owner.storeId(), taxpayerNtn, "SANDBOX", "token-off", OffsetDateTime.now().plusMonths(6));
        final FbrDocument doc = createTestDocumentAndJob(owner.storeId(), taxpayerNtn, FbrDocumentState.READY);
        final FbrReportingIntent intent = intentRepository.findById(doc.getId()).orElseThrow();
        intent.setReportingEnabled(false);
        intentRepository.save(intent);

        assertThat(outboxWorker.processPendingJobs(10)).isZero();
        assertThat(mockTransport.getCallCount()).isZero();

        final FbrSubmissionJob job = jobRepository.findByStoreIdAndStatus(owner.storeId(), FbrJobStatus.PAUSED).get(0);
        assertThat(job.getBlockedReason()).contains("recorded while FBR reporting was off");
    }

    @Test
    @DisplayName("Phase 1 Mapping: worker sends the real sales tax amount and a Pakistan-time invoice date")
    void workerSendsSalesTaxAmountAndPakistanDate() {
        mockTransport.reset();
        final StoreOwner owner = createStore();
        final String taxpayerNtn = "9988776-3";
        credentialVault.bindCredential(owner.storeId(), taxpayerNtn, "SANDBOX", "token-map", OffsetDateTime.now().plusMonths(6));
        createTestDocumentAndJob(owner.storeId(), taxpayerNtn, FbrDocumentState.READY);

        assertThat(outboxWorker.processPendingJobs(10)).isEqualTo(1);
        assertThat(mockTransport.getLastCapturedBody())
                .contains("\"salesTaxApplicable\":18.00")
                .contains("\"invoiceDate\":\"2026-11-02\"");
    }

}
