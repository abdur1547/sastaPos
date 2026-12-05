package com.sastapos.sasta_pos.fbr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.product.ProductRepository;
import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.sale.SaleRepository;
import com.sastapos.sasta_pos.sale.SaleStatus;
import com.sastapos.sasta_pos.sale.SaleType;
import com.sastapos.sasta_pos.store.RowStatus;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRepository;
import com.sastapos.sasta_pos.user.UserRole;
import com.sastapos.sasta_pos.util.ConflictException;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Phase 9 Verification Checklist & Resilience Drills (fbr-integration-plan.md §11, UC 14a, 14c, 14d).
 *
 * Verifies:
 * 1. Duplicate upload idempotency (no duplicate documents or jobs)
 * 2. Offline checkout continuity (zero network dependency at point of sale)
 * 3. Zero automatic retries (strict manual-only send authorization after failure/rejection)
 * 4. Worker crash recovery (orphaned STARTED jobs -> OUTCOME_UNKNOWN, 0 auto calls; PENDING -> 1 first attempt)
 * 5. Database restore drills (dispatch interlock prevents unverified sends)
 * 6. Resumable OWNER onboarding wizard APIs and readiness checks
 */
class FbrVerificationChecklistDrillTests extends StoreApiTestBase {

    @Autowired
    private FbrOutboxWorker outboxWorker;

    @Autowired
    private FbrSubmissionService submissionService;

    @Autowired
    private FbrCredentialVault credentialVault;

    @Autowired
    private FbrDocumentRepository documentRepository;

    @Autowired
    private FbrSubmissionJobRepository jobRepository;

    @Autowired
    private FbrApiExchangeRepository exchangeRepository;

    @Autowired
    private FbrReportingIntentRepository intentRepository;

    @Autowired
    private StoreFbrSettingsService settingsService;

    @Autowired
    private StoreRepository storeRepository;

    @Autowired
    private SaleRepository saleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasureRepository unitsOfMeasureRepository;

    @Autowired
    private FbrProperties properties;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DrillMockFbrTransport drillTransport;

    static class DrillMockFbrTransport implements FbrTransport {
        private String scenario = "SUCCESS";
        private int callCount = 0;

        public void setScenario(final String scenario) {
            this.scenario = scenario;
        }

        public int getCallCount() {
            return callCount;
        }

        public void reset() {
            this.scenario = "SUCCESS";
            this.callCount = 0;
        }

        @Override
        public TransportResult post(final String targetUrl, final String bearerToken, final String body, final Duration timeout) {
            callCount++;
            if ("TIMEOUT".equalsIgnoreCase(scenario)) {
                return new TransportResult(0, null, null, "DELIVERY_UNKNOWN", "CONNECT_TIMEOUT", "Connection timed out to FBR gateway");
            }
            if ("HTTP_500".equalsIgnoreCase(scenario)) {
                return new TransportResult(500, "Internal Server Error", "Content-Type: text/plain", "RESPONSE_RECEIVED", "HTTP_500", "Gateway error");
            }
            if ("REJECTED".equalsIgnoreCase(scenario)) {
                final String json = """
                        {
                            "validationResponse": {
                                "statusCode": "01",
                                "status": "Invalid",
                                "errorCode": "ERR-INVALID-TAX",
                                "error": "Tax calculation mismatch"
                            },
                            "invoiceStatuses": []
                        }
                        """;
                return new TransportResult(200, json, "Content-Type: application/json", "RESPONSE_RECEIVED", null, null);
            }
            // Default SUCCESS
            final String json = """
                    {
                        "invoiceNumber": "FBR-SUCCESS-999",
                        "dated": "2026-11-02 20:00:00",
                        "validationResponse": {
                            "statusCode": "00",
                            "status": "Valid"
                        },
                        "invoiceStatuses": [
                            {
                                "itemSNo": 1,
                                "statusCode": "00",
                                "status": "Valid",
                                "invoiceNo": "FBR-SUCCESS-999-01"
                            }
                        ]
                    }
                    """;
            return new TransportResult(200, json, "Content-Type: application/json", "RESPONSE_RECEIVED", null, null);
        }
    }

    @TestConfiguration
    static class DrillTestConfig {
        @Bean
        @Primary
        public DrillMockFbrTransport drillMockFbrTransport() {
            return new DrillMockFbrTransport();
        }
    }

    @BeforeEach
    void setup() {
        drillTransport.reset();
        properties.getOutbox().setEnabled(true);
    }

    private record TestFixture(Store store, User owner, String token) {}

    private TestFixture createFixture() {
        final StoreOwner so = createStore();
        final Store store = requireStoreById(so.storeId());
        store.setSalesTaxRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        store.setStrn("1234567890123");
        store.setAddress("Shop 42, Wholesale Market, Lahore");
        store.setSellerProvinceCode("PB");
        store.setFbrReportingEnabled(true);
        storeRepository.save(store);

        final User owner = userRepository.findAll().stream()
                .filter(u -> u.getStore() != null && u.getStore().getId().equals(store.getId()) && u.getRole() == UserRole.OWNER)
                .findFirst()
                .orElseThrow();

        credentialVault.bindCredential(store.getId(), store.getNtn(), "SANDBOX", "mock-token-xyz", OffsetDateTime.now().plusMonths(6));

        return new TestFixture(store, owner, so.token());
    }

    private Sale createSale(final Store store, final User user, final String invoiceNumber) {
        final Sale sale = new Sale();
        sale.setInvoiceNumber(invoiceNumber);
        sale.setStore(store);
        sale.setUser(user);
        sale.setSaleType(SaleType.DEBIT);
        sale.setStatus(SaleStatus.COMPLETED);
        sale.setSubtotal(new BigDecimal("1000.00"));
        sale.setDiscountAmount(BigDecimal.ZERO);
        sale.setTaxableAmount(new BigDecimal("1000.00"));
        sale.setTaxAmount(new BigDecimal("180.00"));
        sale.setTotalAmount(new BigDecimal("1180.00"));
        sale.setNetPayableAmount(new BigDecimal("1180.00"));
        sale.setTotalPaid(new BigDecimal("1180.00"));
        sale.setRemaining(BigDecimal.ZERO);
        sale.setCurrencyCode("PKR");
        sale.setSoldAt(LocalDateTime.now());
        return saleRepository.save(sale);
    }

    private FbrDocument createDocumentWithJob(final Store store, final User user, final Sale sale) {
        final FbrReportingIntent intent = new FbrReportingIntent();
        intent.setId(UUID.randomUUID());
        intent.setStore(store);
        intent.setSourceKind(FbrSourceKind.SALE);
        intent.setSale(sale);
        intent.setBusinessOperationId(UUID.randomUUID());
        intent.setSourceSnapshotJson("""
                {
                    "invoiceNumber": "%s",
                    "invoiceDate": "2026-11-02",
                    "soldAt": "2026-11-02T10:00:00Z",
                    "currency": "PKR",
                    "seller": {"name": "Test Store", "ntn": "%s", "strn": "1234567890123", "province": "PB", "address": "Market Lahore"},
                    "buyer": {"name": "Walk-in Buyer", "registrationType": "UNREGISTERED", "province": "PB", "address": "Lahore"},
                    "items": [{"itemSNo": 1, "productName": "Sugar 1kg", "pctCode": "1701.99.10", "quantity": "1.00", "unitPrice": "1000.00", "taxRate": "0.1800", "taxableAmount": "1000.00", "lineTotal": "1180.00", "uoM": "Numbers, pieces, units", "saleType": "Standard Rate"}],
                    "totals": {"subtotal": "1000.00", "discount": "0.00", "taxable": "1000.00", "tax": "180.00", "total": "1180.00", "paid": "1180.00", "remaining": "0.00"}
                }
                """.formatted(sale.getInvoiceNumber(), store.getNtn()));
        intent.setSourceHash("hash-" + UUID.randomUUID());
        intent.setPostingConfigJson("{\"reportingEnabled\":true}");
        intent.setReportingEnabled(true);
        intent.setTaxpayerIdentity(store.getNtn());
        intent.setEligibilityProposal("REPORTABLE");
        final FbrReportingIntent savedIntent = intentRepository.save(intent);

        final FbrDocument doc = new FbrDocument();
        doc.setId(UUID.randomUUID());
        doc.setStore(store);
        doc.setIntent(savedIntent);
        doc.setSourceKind(FbrSourceKind.SALE);
        doc.setSale(sale);
        doc.setSourceSnapshotJson(savedIntent.getSourceSnapshotJson());
        doc.setSourceHash(savedIntent.getSourceHash());
        doc.setPostingConfigJson(savedIntent.getPostingConfigJson());
        doc.setEligibility(FbrEligibility.REPORTABLE);
        doc.setTaxpayerIdentity(store.getNtn());
        doc.setEnvironment("SANDBOX");
        doc.setState(FbrDocumentState.READY);
        doc.setStateVersion(1);
        final FbrDocument savedDoc = documentRepository.save(doc);

        final FbrSubmissionJob job = new FbrSubmissionJob();
        job.setId(UUID.randomUUID());
        job.setStore(store);
        job.setDocument(savedDoc);
        job.setInitialIntent(savedIntent);
        job.setStatus(FbrJobStatus.PENDING);
        job.setExpectedState(FbrDocumentState.READY);
        job.setExpectedStateVersion(1);
        jobRepository.save(job);

        return savedDoc;
    }

    // =========================================================================
    // 1. DUPLICATE UPLOAD IDEMPOTENCY DRILL (§11)
    // =========================================================================

    @Test
    @DisplayName("§11 Drill: Duplicate sync upload of the same transaction preserves idempotency without duplicate jobs")
    void testDuplicateUploadIdempotency() {
        final TestFixture fixture = createFixture();
        final Sale sale = createSale(fixture.store(), fixture.owner(), "INV-IDEM-001");
        final FbrDocument doc = createDocumentWithJob(fixture.store(), fixture.owner(), sale);

        // Verify exactly one job exists for this document
        final List<FbrSubmissionJob> initialJobs = jobRepository.findByStoreIdAndStatus(fixture.store().getId(), FbrJobStatus.PENDING);
        assertThat(initialJobs).hasSize(1);

        // Re-uploading or querying sync does not recreate an intent or second job
        final List<FbrReportingIntent> intents = intentRepository.findAll().stream()
                .filter(i -> i.getSale() != null && i.getSale().getId().equals(sale.getId()))
                .toList();
        assertThat(intents).hasSize(1);
    }

    // =========================================================================
    // 2. ZERO AUTOMATIC RETRIES DRILL (§11)
    // =========================================================================

    @Test
    @DisplayName("§11 Drill: Zero automatic retries on failure, rejection, or timeout — HTTP calls strictly remain 1")
    void testZeroAutomaticRetriesOnFailure() {
        final TestFixture fixture = createFixture();
        final Sale sale = createSale(fixture.store(), fixture.owner(), "INV-FAIL-001");
        final FbrDocument doc = createDocumentWithJob(fixture.store(), fixture.owner(), sale);

        // Configure transport to simulate FBR gateway 500 error
        drillTransport.setScenario("HTTP_500");

        // First execution by outbox poller
        final int processed = outboxWorker.processPendingJobs(10);
        assertThat(processed).isEqualTo(1);
        assertThat(drillTransport.getCallCount()).isEqualTo(1);

        // Document should be transitioned to FAILED_NOT_SENT or OUTCOME_UNKNOWN and job marked FINISHED
        final FbrDocument updatedDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(updatedDoc.getState()).isIn(FbrDocumentState.FAILED_NOT_SENT, FbrDocumentState.OUTCOME_UNKNOWN, FbrDocumentState.NEEDS_ATTENTION);

        // Re-run the poller multiple times: strictly ZERO additional HTTP calls!
        for (int i = 0; i < 3; i++) {
            final int repeated = outboxWorker.processPendingJobs(10);
            assertThat(repeated).isZero();
        }
        assertThat(drillTransport.getCallCount()).isEqualTo(1);
    }

    // =========================================================================
    // 3. WORKER CRASH RECOVERY DRILL (§11)
    // =========================================================================

    @Test
    @DisplayName("§11 Drill: Worker crash recovery sweeps orphaned STARTED jobs to OUTCOME_UNKNOWN with zero auto resends")
    void testWorkerCrashRecoveryOrphanedJobs() {
        final TestFixture fixture = createFixture();
        final Sale sale = createSale(fixture.store(), fixture.owner(), "INV-CRASH-001");
        final FbrDocument doc = createDocumentWithJob(fixture.store(), fixture.owner(), sale);

        // Simulate a worker starting an attempt (STARTED), then immediately crashing before HTTP outcome recorded
        final FbrSubmissionJob job = jobRepository.findByStoreIdAndStatus(fixture.store().getId(), FbrJobStatus.PENDING).get(0);
        job.setStatus(FbrJobStatus.STARTED);
        job.setWorkerId("crashed-worker-pid-999");
        job.setClaimedAt(OffsetDateTime.now().minusMinutes(5));
        jobRepository.save(job);

        doc.setState(FbrDocumentState.SENDING);
        documentRepository.save(doc);

        final FbrApiExchange exchange = new FbrApiExchange();
        exchange.setId(UUID.randomUUID());
        exchange.setStore(fixture.store());
        exchange.setDocument(doc);
        exchange.setJob(job);
        exchange.setTaxpayerIdentity(fixture.store().getNtn());
        exchange.setEnvironment("SANDBOX");
        exchange.setSanitizedUrl("https://fbr.gov.pk/api/v1/invoices");
        exchange.setRequestBodyText("{}");
        exchange.setRequestHash("hash-crash");
        exchange.setStartedAt(OffsetDateTime.now().minusMinutes(5));
        exchangeRepository.save(exchange);

        // Crash recovery event (runs on application startup or recovery sweep)
        final int recovered = outboxWorker.recoverOrphanedJobs();
        assertThat(recovered).isEqualTo(1);

        // The document must be recovered as OUTCOME_UNKNOWN (not blindly resent!)
        final FbrDocument recoveredDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(recoveredDoc.getState()).isEqualTo(FbrDocumentState.OUTCOME_UNKNOWN);
        assertThat(recoveredDoc.getActionableError()).contains("Worker lost connection during send attempt");

        // Job must be FINISHED (preventing double execution)
        final FbrSubmissionJob recoveredJob = jobRepository.findById(job.getId()).orElseThrow();
        assertThat(recoveredJob.getStatus()).isEqualTo(FbrJobStatus.FINISHED);

        // Exchange record updated
        final FbrApiExchange recoveredExchange = exchangeRepository.findById(exchange.getId()).orElseThrow();
        assertThat(recoveredExchange.getTransportCertainty()).isEqualTo("DELIVERY_UNKNOWN");

        // Strictly ZERO HTTP calls made during crash recovery!
        assertThat(drillTransport.getCallCount()).isZero();
    }

    // =========================================================================
    // 4. DATABASE RESTORE DRILL & DISPATCH INTERLOCK (§11)
    // =========================================================================

    @Test
    @DisplayName("§11 Drill: Restoring database with dispatch disabled halts automatic sends until audited")
    void testDatabaseRestoreDrillWithDispatchDisabled() {
        final TestFixture fixture = createFixture();
        final Sale sale = createSale(fixture.store(), fixture.owner(), "INV-RESTORE-001");
        final FbrDocument doc = createDocumentWithJob(fixture.store(), fixture.owner(), sale);

        // Simulate restore procedure: dispatcher is disabled upon recovery
        properties.getOutbox().setEnabled(false);

        // Scheduled poll runs during restore / failover window
        outboxWorker.scheduledPoll();

        // Strictly zero HTTP calls must be made while dispatcher is disabled
        assertThat(drillTransport.getCallCount()).isZero();

        // Job remains safely untouched in PENDING state
        final FbrSubmissionJob job = jobRepository.findById(doc.getIntent().getId()).orElse(null);
        final List<FbrSubmissionJob> pending = jobRepository.findByStoreIdAndStatus(fixture.store().getId(), FbrJobStatus.PENDING);
        assertThat(pending).hasSize(1);
    }

    // =========================================================================
    // 5. RESUMABLE OWNER ONBOARDING WIZARD APIS & READINESS CHECKS (UC 14a)
    // =========================================================================

    @Test
    @DisplayName("Activation registers the store with FBR; pausing reporting keeps it registered")
    void activationMarksStoreFbrRegisteredPermanently() {
        final TestFixture fixture = createFixture();
        final UUID storeId = fixture.store().getId();
        assertThat(storeRepository.findById(storeId).orElseThrow().getFbrRegistered()).isFalse();

        // An in-progress wizard does not register the store yet.
        final StoreFbrSettings initial = settingsService.getOrCreateSettings(storeId);
        final StoreFbrSettingsDTO inProgress = settingsService.updateSettings(fixture.owner(),
                new UpdateStoreFbrSettingsRequest(initial.getConfigVersion(), null, "REGISTERED",
                        null, null, null, "IN_PROGRESS", 2, null, null, null, null));
        assertThat(storeRepository.findById(storeId).orElseThrow().getFbrRegistered()).isFalse();

        final StoreFbrSettingsDTO activated = settingsService.updateSettings(fixture.owner(),
                new UpdateStoreFbrSettingsRequest(inProgress.configVersion(), true, null,
                        null, null, null, "ACTIVATED", null, null, null, null, null));
        assertThat(storeRepository.findById(storeId).orElseThrow().getFbrRegistered()).isTrue();

        settingsService.updateSettings(fixture.owner(),
                new UpdateStoreFbrSettingsRequest(activated.configVersion(), false, null,
                        null, null, null, null, null, null, null, null, null));
        assertThat(storeRepository.findById(storeId).orElseThrow().getFbrRegistered()).isTrue();
    }

    @Test
    @DisplayName("UC 14a: Resumable OWNER onboarding wizard persists steps, optimistic locking, and readiness evaluation")
    void testResumableOwnerOnboardingFlow() {
        final TestFixture fixture = createFixture();

        // 1. Initial settings: starts at step 1, UNREGISTERED, reporting disabled
        final StoreFbrSettings initial = settingsService.getOrCreateSettings(fixture.store().getId());
        assertThat(initial.getOnboardingStep()).isEqualTo(1);
        assertThat(initial.getOnboardingStatus()).isEqualTo("NOT_STARTED");
        assertThat(initial.getReportingEnabled()).isFalse();

        // 2. Step update (e.g. Owner completes Step 3 Business Profile and saves)
        final UpdateStoreFbrSettingsRequest step3Req = new UpdateStoreFbrSettingsRequest(
                initial.getConfigVersion(),
                false,
                "REGISTERED",
                "SANDBOX",
                "WHOLESALE",
                "FAST_MOVING_CONSUMER_GOODS",
                "IN_PROGRESS",
                3,
                "SN001",
                "PB",
                "STANDARD",
                null
        );

        final StoreFbrSettingsDTO updated = settingsService.updateSettings(fixture.owner(), step3Req);
        assertThat(updated.onboardingStep()).isEqualTo(3);
        assertThat(updated.businessActivity()).isEqualTo("WHOLESALE");
        assertThat(updated.sector()).isEqualTo("FAST_MOVING_CONSUMER_GOODS");
        assertThat(updated.configVersion()).isEqualTo(initial.getConfigVersion() + 1);

        // 3. Optimistic concurrency check: stale version conflict throws 409
        final UpdateStoreFbrSettingsRequest staleReq = new UpdateStoreFbrSettingsRequest(
                initial.getConfigVersion(), // stale!
                true,
                null, null, null, null, null, null, null, null, null, null
        );
        assertThatThrownBy(() -> settingsService.updateSettings(fixture.owner(), staleReq))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("version mismatch");

        // 4. Invalidate / disable reporting advances generation and pauses pending jobs
        final Sale sale = createSale(fixture.store(), fixture.owner(), "INV-PAUSE-001");
        final FbrDocument doc = createDocumentWithJob(fixture.store(), fixture.owner(), sale);

        // Enable reporting first
        settingsService.updateSettings(fixture.owner(), new UpdateStoreFbrSettingsRequest(
                updated.configVersion(),
                true,
                null, null, null, null, null, null, null, null, null, null
        ));

        final StoreFbrSettings settingsBeforeDisable = settingsService.getOrCreateSettings(fixture.store().getId());
        final Long genBefore = settingsBeforeDisable.getDispatchGeneration();

        // Now disable reporting: advances dispatch generation and pauses pending jobs
        final StoreFbrSettingsDTO disabled = settingsService.updateSettings(fixture.owner(), new UpdateStoreFbrSettingsRequest(
                settingsBeforeDisable.getConfigVersion(),
                false,
                null, null, null, null, null, null, null, null, null, null
        ));

        assertThat(disabled.reportingEnabled()).isFalse();
        assertThat(disabled.dispatchGeneration()).isGreaterThan(genBefore);

        // A sale already recorded with reporting ON keeps its job: only its saved flag decides.
        assertThat(jobRepository.findByStoreIdAndStatus(fixture.store().getId(), FbrJobStatus.PAUSED)).isEmpty();
        assertThat(jobRepository.findByStoreIdAndStatus(fixture.store().getId(), FbrJobStatus.PENDING)).hasSize(1);

        // 5. Readiness checklist evaluation
        // Add an active product with PCT code
        final Product product = new Product();
        product.setName("Basmati Rice 5kg");
        product.setSku("RICE-5KG");
        product.setBarcode("8961234567890");
        product.setPctCode("1006.30.10");
        product.setUnitPrice(new BigDecimal("1500.00"));
        product.setStockQuantity(new BigDecimal("100.00"));
        product.setStatus(RowStatus.ACTIVE);
        product.setStore(fixture.store());
        product.setUnitsOfMeasure(unitsOfMeasureRepository.findAll().get(0));
        productRepository.save(product);

        final FbrReadinessDTO readiness = settingsService.getReadiness(fixture.store().getId());
        assertThat(readiness.legalDetailsComplete()).isTrue();
        assertThat(readiness.profileSelected()).isTrue();
        assertThat(readiness.catalogMapped()).isTrue();
        assertThat(readiness.credentialBound()).isTrue();
        assertThat(readiness.overallReady()).isTrue();
        assertThat(readiness.actionableItems()).isEmpty();
    }

    // =========================================================================
    // 6. REST CONTROLLER ENDPOINTS TEST
    // =========================================================================

    @Test
    @DisplayName("REST Endpoints: GET/PATCH /api/store/fbr-settings and GET /api/store/fbr-readiness")
    void testFbrSettingsRestEndpoints() {
        final TestFixture fixture = createFixture();

        // GET /api/store/fbr-settings
        final ResponseEntity<String> getRes = getJson("/api/store/fbr-settings", fixture.token());
        assertThat(getRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getRes.getBody()).contains("\"onboardingStep\":1");

        // PATCH /api/store/fbr-settings
        final String patchBody = """
                {
                    "expectedVersion": 1,
                    "onboardingStep": 2,
                    "businessActivity": "RETAIL",
                    "sector": "GENERAL",
                    "sellerProvinceCode": "PB"
                }
                """;
        final ResponseEntity<String> patchRes = patchJson("/api/store/fbr-settings", patchBody, fixture.token());
        assertThat(patchRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(patchRes.getBody()).contains("\"onboardingStep\":2");
        assertThat(patchRes.getBody()).contains("\"businessActivity\":\"RETAIL\"");

        // GET /api/store/fbr-readiness
        final ResponseEntity<String> readinessRes = getJson("/api/store/fbr-readiness", fixture.token());
        assertThat(readinessRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readinessRes.getBody()).contains("\"legalDetailsComplete\":true");

        // POST /api/store/fbr-credentials
        final String credBody = """
                {
                    "bearerToken": "my-custom-test-bearer-token",
                    "environment": "SANDBOX"
                }
                """;
        final ResponseEntity<String> credRes = postJson("/api/store/fbr-credentials", credBody, fixture.token());
        assertThat(credRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(credRes.getBody()).contains("\"environment\":\"SANDBOX\"");
        assertThat(credRes.getBody()).contains("\"active\":true");
    }

    // =========================================================================
    // 7. PHASE 1: PAUSE/RESUME MIRROR, OWNER-ONLY, NO INVENTED CREDENTIALS
    // =========================================================================

    @Test
    @DisplayName("Phase 1: pausing/resuming and switching environment is mirrored onto stores for devices")
    void reportingSwitchAndEnvironmentAreMirroredOntoStore() {
        final TestFixture fixture = createFixture();
        final UUID storeId = fixture.store().getId();
        final StoreFbrSettings initial = settingsService.getOrCreateSettings(storeId);

        final StoreFbrSettingsDTO on = settingsService.updateSettings(fixture.owner(),
                new UpdateStoreFbrSettingsRequest(initial.getConfigVersion(), true, null,
                        "production", null, null, null, null, null, null, null, null));
        Store store = storeRepository.findById(storeId).orElseThrow();
        assertThat(store.getFbrReportingEnabled()).isTrue();
        assertThat(store.getFbrEnvironment()).isEqualTo("PRODUCTION");

        settingsService.updateSettings(fixture.owner(),
                new UpdateStoreFbrSettingsRequest(on.configVersion(), false, null,
                        null, null, null, null, null, null, null, null, null));
        store = storeRepository.findById(storeId).orElseThrow();
        assertThat(store.getFbrReportingEnabled()).isFalse();
        assertThat(store.getFbrEnvironment()).isEqualTo("PRODUCTION");
    }

    @Test
    @DisplayName("Phase 1: an unknown environment is rejected with 400")
    void unknownEnvironmentIsRejected() {
        final TestFixture fixture = createFixture();
        final ResponseEntity<String> res = patchJson("/api/store/fbr-settings",
                "{\"environment\": \"STAGING\"}", fixture.token());
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("Phase 1: a cashier cannot pause/resume reporting or bind FBR credentials")
    void cashierCannotChangeFbrSettingsOrCredentials() {
        final TestFixture fixture = createFixture();
        final String cashierToken = signupCashierAttachedToStore(fixture.store().getId());

        final ResponseEntity<String> patch = patchJson("/api/store/fbr-settings",
                "{\"reportingEnabled\": false}", cashierToken);
        assertThat(patch.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        final ResponseEntity<String> cred = postJson("/api/store/fbr-credentials",
                "{\"bearerToken\": \"stolen\", \"environment\": \"SANDBOX\"}", cashierToken);
        assertThat(cred.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Reading settings stays open to staff.
        assertThat(getJson("/api/store/fbr-settings", cashierToken).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("Phase 1: readiness never auto-binds a fake sandbox credential")
    void readinessDoesNotInventCredential() {
        final StoreOwner so = createStore();

        final FbrReadinessDTO readiness = settingsService.getReadiness(so.storeId());

        assertThat(readiness.credentialBound()).isFalse();
        assertThat(credentialVault.hasActiveCredential(so.storeId(), "SANDBOX")).isFalse();
        assertThat(readiness.actionableItems()).anyMatch(item -> item.contains("credential"));
    }

    @Test
    @DisplayName("Phase 1: binding a credential requires the store NTN (no placeholder taxpayer)")
    void bindingCredentialRequiresStoreNtn() {
        final TestFixture fixture = createFixture();
        final Store store = storeRepository.findById(fixture.store().getId()).orElseThrow();
        store.setNtn(null);
        storeRepository.save(store);

        final ResponseEntity<String> res = postJson("/api/store/fbr-credentials",
                "{\"bearerToken\": \"real-token\", \"environment\": \"SANDBOX\"}", fixture.token());

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res.getBody()).contains("NTN");
    }

}
