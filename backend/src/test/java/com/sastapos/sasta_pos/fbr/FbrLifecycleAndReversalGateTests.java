package com.sastapos.sasta_pos.fbr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sastapos.sasta_pos.auth.support.TestDataFactory;
import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.sale.SaleRepository;
import com.sastapos.sasta_pos.sale.SaleService;
import com.sastapos.sasta_pos.sale.SaleStatus;
import com.sastapos.sasta_pos.sale.SaleType;
import com.sastapos.sasta_pos.sale.dto.VoidSaleRequestDTO;
import com.sastapos.sasta_pos.sale.dto.VoidSaleResponse;
import com.sastapos.sasta_pos.store.RowStatus;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRepository;
import com.sastapos.sasta_pos.user.UserRole;
import com.sastapos.sasta_pos.util.ConflictException;
import com.sastapos.sasta_pos.util.ForbiddenException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class FbrLifecycleAndReversalGateTests extends StoreApiTestBase {

    @Autowired
    private FbrActionCommandService actionCommandService;

    @Autowired
    private FbrActionCommandRepository commandRepository;

    @Autowired
    private FbrDocumentRepository documentRepository;

    @Autowired
    private FbrSubmissionJobRepository jobRepository;

    @Autowired
    private FbrReportingIntentRepository intentRepository;

    @Autowired
    private SaleService saleService;

    @Autowired
    private SaleRepository saleRepository;

    @Autowired
    private StoreRepository storeRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private FbrReceiptService receiptService;

    private record Fixture(Store store, User owner) {
    }

    private Fixture createFixture() {
        final StoreOwner so = createStore();
        final Store store = requireStoreById(so.storeId());
        store.setFbrRegistered(true);
        store.setFbrReportingEnabled(true);
        storeRepository.save(store);
        final User owner = userRepository.findAll().stream()
                .filter(u -> u.getStore() != null && u.getStore().getId().equals(store.getId()) && u.getRole() == UserRole.OWNER)
                .findFirst()
                .orElseThrow();
        return new Fixture(store, owner);
    }

    private FbrDocument setupDocument(
            final Store store,
            final User user,
            final Sale sale,
            final FbrDocumentState state,
            final String fbrInvoiceId) {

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
                    "seller": {"name": "Test Store", "ntn": "1234567", "province": "PB"},
                    "buyer": {"name": "Walk-in", "registrationType": "UNREGISTERED", "province": "PB"},
                    "items": [{"itemSNo": 1, "productName": "Item 1", "quantity": "1.00", "taxableAmount": "100.00", "salesTaxAmount": "18.00", "lineTotal": "118.00"}]
                }
                """.formatted(sale.getInvoiceNumber()));
        intent.setSourceHash("hash-" + UUID.randomUUID());
        intent.setPostingConfigJson("{\"reportingEnabled\":true}");
        intent.setReportingEnabled(true);
        intent.setTaxpayerIdentity("1234567");
        intent.setEligibilityProposal("REPORTABLE");
        intent.setCreatedAt(OffsetDateTime.now());
        final FbrReportingIntent savedIntent = intentRepository.save(intent);

        final FbrDocument doc = new FbrDocument();
        doc.setId(savedIntent.getId());
        doc.setStore(store);
        doc.setIntent(savedIntent);
        doc.setSourceKind(FbrSourceKind.SALE);
        doc.setSale(sale);
        doc.setSourceSnapshotJson(savedIntent.getSourceSnapshotJson());
        doc.setSourceHash(savedIntent.getSourceHash());
        doc.setPostingConfigJson(savedIntent.getPostingConfigJson());
        doc.setEligibility(FbrEligibility.REPORTABLE);
        doc.setTaxpayerIdentity("1234567");
        doc.setState(state);
        doc.setStateVersion(1);
        doc.setFbrInvoiceId(fbrInvoiceId);
        if (state == FbrDocumentState.ACCEPTED) {
            doc.setAcceptedAt(OffsetDateTime.now());
        }
        doc.setCreatedAt(OffsetDateTime.now());
        doc.setUpdatedAt(OffsetDateTime.now());
        return documentRepository.save(doc);
    }

    private Sale createCompletedSale(final Store store, final User user) {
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
        return saleRepository.save(sale);
    }

    // =========================================================================
    // TASK 1: MANUAL RETRY COMMAND PATTERN (fbr_action_commands, UC 14d)
    // =========================================================================

    @Test
    @DisplayName("Manual Retry: Explicit Owner RETRY queues job on FAILED_NOT_SENT document")
    void testManualRetry_Success() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        final FbrDocument doc = setupDocument(f.store(), f.owner(), sale, FbrDocumentState.FAILED_NOT_SENT, null);

        final UUID commandId = UUID.randomUUID();
        final FbrActionCommandRequest request = new FbrActionCommandRequest(
                commandId,
                FbrAction.RETRY,
                doc.getStateVersion(),
                null,
                "Manual retry after network recovery",
                UUID.randomUUID(),
                null
        );

        final FbrActionCommandResponse response = actionCommandService.executeCommand(f.owner(), doc.getId(), request);

        assertThat(response.receiptStatus()).isEqualTo(FbrReceiptStatus.ACCEPTED);
        assertThat(response.receiptCode()).isEqualTo("SUCCESS");
        assertThat(response.resultJobId()).isNotNull();

        // Document should now be in READY state with incremented version
        final FbrDocument updatedDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(updatedDoc.getState()).isEqualTo(FbrDocumentState.READY);
        assertThat(updatedDoc.getStateVersion()).isEqualTo(2);

        // A new submission job with MANUAL_RETRY trigger should be in PENDING state
        final FbrSubmissionJob job = jobRepository.findById(response.resultJobId()).orElseThrow();
        assertThat(job.getTrigger()).isEqualTo(FbrJobTrigger.MANUAL_RETRY);
        assertThat(job.getStatus()).isEqualTo(FbrJobStatus.PENDING);
        assertThat(job.getCommandId()).isEqualTo(commandId);
    }

    @Test
    @DisplayName("Manual Retry: Idempotent replay with same commandId returns existing receipt without duplicate jobs")
    void testManualRetry_IdempotentReplay() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        final FbrDocument doc = setupDocument(f.store(), f.owner(), sale, FbrDocumentState.REJECTED, null);

        final UUID commandId = UUID.randomUUID();
        final FbrActionCommandRequest request = new FbrActionCommandRequest(
                commandId,
                FbrAction.RETRY,
                doc.getStateVersion(),
                null,
                "Retry attempt 1",
                null,
                null
        );

        final FbrActionCommandResponse firstResponse = actionCommandService.executeCommand(f.owner(), doc.getId(), request);
        assertThat(firstResponse.receiptStatus()).isEqualTo(FbrReceiptStatus.ACCEPTED);

        // Replaying same commandId and request must return existing receipt
        final FbrActionCommandResponse secondResponse = actionCommandService.executeCommand(f.owner(), doc.getId(), request);
        assertThat(secondResponse.commandId()).isEqualTo(firstResponse.commandId());
        assertThat(secondResponse.resultJobId()).isEqualTo(firstResponse.resultJobId());

        // Verify only 1 job was created
        final List<FbrSubmissionJob> jobs = jobRepository.findByStoreIdAndStatus(f.store().getId(), FbrJobStatus.PENDING);
        assertThat(jobs).hasSize(1);
    }

    @Test
    @DisplayName("Manual Retry: Optimistic concurrency control (CAS) rejects stale version")
    void testManualRetry_StaleVersionConflict() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        final FbrDocument doc = setupDocument(f.store(), f.owner(), sale, FbrDocumentState.FAILED_NOT_SENT, null);

        // Document is currently version 1, but client claims version 99
        final UUID commandId = UUID.randomUUID();
        final FbrActionCommandRequest request = new FbrActionCommandRequest(
                commandId,
                FbrAction.RETRY,
                99,
                null,
                "Stale retry",
                null,
                null
        );

        final FbrActionCommandResponse response = actionCommandService.executeCommand(f.owner(), doc.getId(), request);
        assertThat(response.receiptStatus()).isEqualTo(FbrReceiptStatus.STALE_VERSION);
        assertThat(response.receiptCode()).isEqualTo("VERSION_MISMATCH");

        // The command record was saved with STALE_VERSION
        final FbrActionCommand cmd = commandRepository.findById(commandId).orElseThrow();
        assertThat(cmd.getReceiptStatus()).isEqualTo(FbrReceiptStatus.STALE_VERSION);
    }

    @Test
    @DisplayName("Manual Retry: Resending an OUTCOME_UNKNOWN document is blocked (requires reconciliation)")
    void testManualRetry_BlocksUnknownOutcome() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        final FbrDocument doc = setupDocument(f.store(), f.owner(), sale, FbrDocumentState.OUTCOME_UNKNOWN, null);

        final UUID commandId = UUID.randomUUID();
        final FbrActionCommandRequest request = new FbrActionCommandRequest(
                commandId,
                FbrAction.RETRY,
                doc.getStateVersion(),
                null,
                "Blind retry of unknown",
                null,
                null
        );

        assertThatThrownBy(() -> actionCommandService.executeCommand(f.owner(), doc.getId(), request))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("reconciliation");
    }

    @Test
    @DisplayName("Manual Retry: Resending an already ACCEPTED invoice is blocked")
    void testManualRetry_BlocksAcceptedInvoice() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        final FbrDocument doc = setupDocument(f.store(), f.owner(), sale, FbrDocumentState.ACCEPTED, "FBR-INV-12345");

        final UUID commandId = UUID.randomUUID();
        final FbrActionCommandRequest request = new FbrActionCommandRequest(
                commandId,
                FbrAction.SEND,
                doc.getStateVersion(),
                null,
                "Resend accepted",
                null,
                null
        );

        assertThatThrownBy(() -> actionCommandService.executeCommand(f.owner(), doc.getId(), request))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already accepted");
    }

    // =========================================================================
    // TASK 2: FBR VOID/REVERSAL GATE (UC 14e, UC 5b)
    // =========================================================================

    @Test
    @DisplayName("FBR Void Gate: Unaccepted FBR document is cancelled before send upon sale void")
    void testVoidGate_UnacceptedDocument_CancelledBeforeSend() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        final FbrDocument doc = setupDocument(f.store(), f.owner(), sale, FbrDocumentState.READY, null);

        // Pre-existing pending job
        final FbrSubmissionJob job = new FbrSubmissionJob();
        job.setId(UUID.randomUUID());
        job.setStore(f.store());
        job.setDocument(doc);
        job.setStatus(FbrJobStatus.PENDING);
        jobRepository.save(job);

        // Void the sale without reservation
        final VoidSaleRequestDTO voidReq = new VoidSaleRequestDTO();
        voidReq.setVoidReason("Customer returned items before FBR dispatch");

        final VoidSaleResponse response = saleService.voidSale(f.owner(), sale.getId(), voidReq);
        assertThat(response.sale().getSaleStatus()).isEqualTo(SaleStatus.VOIDED);

        // Document should be transitioned to CANCELLED_BEFORE_SEND
        final FbrDocument updatedDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(updatedDoc.getState()).isEqualTo(FbrDocumentState.CANCELLED_BEFORE_SEND);

        // Job should be CANCELLED
        final FbrSubmissionJob updatedJob = jobRepository.findById(job.getId()).orElseThrow();
        assertThat(updatedJob.getStatus()).isEqualTo(FbrJobStatus.CANCELLED);
    }

    @Test
    @DisplayName("FBR Void Gate: Accepted FBR invoice blocks local void without online reservation")
    void testVoidGate_AcceptedInvoice_BlocksVoidWithoutReservation() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        final FbrDocument doc = setupDocument(f.store(), f.owner(), sale, FbrDocumentState.ACCEPTED, "FBR-INV-OFFICIAL-123");

        final VoidSaleRequestDTO voidReq = new VoidSaleRequestDTO();
        voidReq.setVoidReason("Attempt to void accepted invoice directly");

        assertThatThrownBy(() -> saleService.voidSale(f.owner(), sale.getId(), voidReq))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("accepted FBR invoice")
                .hasMessageContaining("VOID_PREPARE");

        // Verify sale was NOT voided
        final Sale untouchedSale = saleRepository.findById(sale.getId()).orElseThrow();
        assertThat(untouchedSale.getStatus()).isEqualTo(SaleStatus.COMPLETED);
    }

    @Test
    @DisplayName("FBR Void Gate: Accepted FBR invoice with online reservation voids locally and generates linked reversal")
    void testVoidGate_AcceptedInvoice_GeneratesVerifiedReversal() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        final FbrDocument doc = setupDocument(f.store(), f.owner(), sale, FbrDocumentState.ACCEPTED, "FBR-INV-OFFICIAL-789");

        // 1. Owner requests VOID_PREPARE online reservation
        final UUID commandId = UUID.randomUUID();
        final FbrActionCommandRequest prepReq = new FbrActionCommandRequest(
                commandId,
                FbrAction.VOID_PREPARE,
                doc.getStateVersion(),
                null,
                "Customer requested order cancellation",
                UUID.randomUUID(),
                null
        );

        final FbrActionCommandResponse prepResponse = actionCommandService.executeCommand(f.owner(), doc.getId(), prepReq);
        assertThat(prepResponse.receiptStatus()).isEqualTo(FbrReceiptStatus.RESERVED);
        assertThat(prepResponse.receiptCode()).isEqualTo("REVERSAL_REQUIRED");
        assertThat(prepResponse.reservationId()).isNotNull();

        final UUID reservationId = prepResponse.reservationId();

        // 2. Owner executes sale void passing reservationId
        final VoidSaleRequestDTO voidReq = new VoidSaleRequestDTO();
        voidReq.setVoidReason("Customer requested order cancellation");
        voidReq.setReservationId(reservationId);
        voidReq.setBusinessOperationId(prepReq.businessOperationId());

        final VoidSaleResponse voidResponse = saleService.voidSale(f.owner(), sale.getId(), voidReq);
        assertThat(voidResponse.sale().getSaleStatus()).isEqualTo(SaleStatus.VOIDED);

        // 3. Verify original FbrDocument remains ACCEPTED (never cancelled or mutated)
        final FbrDocument originalDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertThat(originalDoc.getState()).isEqualTo(FbrDocumentState.ACCEPTED);
        assertThat(originalDoc.getFbrInvoiceId()).isEqualTo("FBR-INV-OFFICIAL-789");

        // 4. Verify reservation was marked CONSUMED
        final FbrActionCommand reservation = commandRepository.findByReservationIdAndStoreId(reservationId, f.store().getId()).orElseThrow();
        assertThat(reservation.getReservationStatus()).isEqualTo(FbrReservationStatus.CONSUMED);

        // 5. Verify a new linked FbrDocument was created for SALE_VOID reversal
        final List<FbrDocument> allDocs = documentRepository.findAllByStoreIdAndSaleId(f.store().getId(), sale.getId());
        assertThat(allDocs).hasSize(2);

        final FbrDocument reversalDoc = allDocs.stream()
                .filter(d -> d.getSourceKind() == FbrSourceKind.SALE_VOID)
                .findFirst()
                .orElseThrow();

        assertThat(reversalDoc.getOriginalDocument().getId()).isEqualTo(originalDoc.getId());
        assertThat(reversalDoc.getState()).isEqualTo(FbrDocumentState.READY);
        assertThat(reversalDoc.getEligibility()).isEqualTo(FbrEligibility.REPORTABLE);

        // 6. Verify an outbox submission job was enqueued for this reversal
        final List<FbrSubmissionJob> pendingJobs = jobRepository.findByStoreIdAndStatus(f.store().getId(), FbrJobStatus.PENDING);
        assertThat(pendingJobs).anyMatch(j -> j.getDocument().getId().equals(reversalDoc.getId()));
    }

    @Test
    @DisplayName("FBR Void Gate: Cashier cannot perform VOID_PREPARE (Owner only)")
    void testVoidGate_CashierForbidden() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        final FbrDocument doc = setupDocument(f.store(), f.owner(), sale, FbrDocumentState.ACCEPTED, "FBR-INV-CASHIER-TEST");

        // Create a cashier user
        final User cashier = new User();
        cashier.setName(TestDataFactory.personName());
        cashier.setEmail(TestDataFactory.uniqueEmail());
        cashier.setPasswordHash("hashed");
        cashier.setRole(UserRole.CASHIER);
        cashier.setStatus(RowStatus.ACTIVE);
        cashier.setStore(f.store());
        userRepository.save(cashier);

        final FbrActionCommandRequest prepReq = new FbrActionCommandRequest(
                UUID.randomUUID(),
                FbrAction.VOID_PREPARE,
                doc.getStateVersion(),
                null,
                "Cashier void attempt",
                null,
                null
        );

        assertThatThrownBy(() -> actionCommandService.executeCommand(cashier, doc.getId(), prepReq))
                .isInstanceOf(ForbiddenException.class);
    }

    // =========================================================================
    // TASK 3: RECEIPT GENERATION & ADDENDA (UC 14e, Section 7 & 9)
    // =========================================================================

    @Test
    @DisplayName("Receipt Addenda: Generates official FBR receipt addendum with QR code when ACCEPTED")
    void testReceiptAddendum_OfficialAccepted() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        setupDocument(f.store(), f.owner(), sale, FbrDocumentState.ACCEPTED, "FBR-OFFICIAL-INV-100200");

        final FbrReceiptAddendumDTO addendum = receiptService.generateReceiptAddendum(f.store().getId(), sale.getId());

        assertThat(addendum.fbrStatus()).isEqualTo("ACCEPTED");
        assertThat(addendum.fbrInvoiceId()).isEqualTo("FBR-OFFICIAL-INV-100200");
        assertThat(addendum.isProvisional()).isFalse();
        assertThat(addendum.qrCodeData()).contains("FBR_INV:FBR-OFFICIAL-INV-100200");

        final String lines = String.join("\n", addendum.addendumLines());
        assertThat(lines).contains("OFFICIAL FBR FISCAL INVOICE");
        assertThat(lines).contains("FBR Inv #: FBR-OFFICIAL-INV-100200");
        assertThat(lines).doesNotContain("PROVISIONAL");
    }

    @Test
    @DisplayName("Receipt Addenda: Generates provisional receipt addendum with provisional QR code when offline or unaccepted")
    void testReceiptAddendum_ProvisionalOffline() {
        final Fixture f = createFixture();
        final Sale sale = createCompletedSale(f.store(), f.owner());
        setupDocument(f.store(), f.owner(), sale, FbrDocumentState.READY, null);

        final FbrReceiptAddendumDTO addendum = receiptService.generateReceiptAddendum(f.store().getId(), sale.getId());

        assertThat(addendum.fbrStatus()).isEqualTo("READY");
        assertThat(addendum.fbrInvoiceId()).isNull();
        assertThat(addendum.isProvisional()).isTrue();
        assertThat(addendum.qrCodeData()).contains("PROVISIONAL_FBR");
        assertThat(addendum.qrCodeData()).contains(sale.getInvoiceNumber());

        final String lines = String.join("\n", addendum.addendumLines());
        assertThat(lines).contains("PROVISIONAL FISCAL INVOICE");
        assertThat(lines).contains("Status: Awaiting FBR Sync / Acceptance");
        assertThat(lines).doesNotContain("OFFICIAL FBR FISCAL INVOICE");
    }

}
