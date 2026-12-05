package com.sastapos.sasta_pos.fbr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.util.NotFoundException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Maps uploaded reporting intents to canonical fbr_documents and enqueues initial submission jobs.
 * Enforces exactly one initial job per intent, guarantees idempotency on duplicate uploads,
 * and handles reversal/cancellation lifecycle for sales voids.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FbrDocumentService {

    private final FbrReportingIntentRepository intentRepository;
    private final FbrDocumentRepository documentRepository;
    private final FbrSubmissionJobRepository jobRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final StoreRepository storeRepository;
    private final FbrEligibilityPolicy eligibilityPolicy;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Transactional
    public FbrDocument processIntent(final UUID storeId, final UUID intentId, final Map<String, Object> values) {
        final Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new NotFoundException("Store not found: " + storeId));

        final String sourceHash = (String) values.get("source_hash");

        // Idempotency check: if document already exists for this intent, return existing
        final Optional<FbrDocument> existing = documentRepository.findByStoreIdAndIntentId(storeId, intentId);
        if (existing.isPresent()) {
            final FbrDocument doc = existing.get();
            if (!doc.getSourceHash().equals(sourceHash)) {
                throw new com.sastapos.sasta_pos.bulk.BulkValidationException("Conflicting canonical document for intent ID " + intentId);
            }
            log.info("FbrDocument already exists for intent {}, skipping duplicate creation", intentId);
            return doc;
        }

        final FbrReportingIntent intent = intentRepository.findByIdAndStoreId(intentId, storeId)
                .orElseThrow(() -> new NotFoundException("FbrReportingIntent not found: " + intentId));

        // Evaluate authoritative eligibility and document state
        final FbrEligibilityPolicy.EvaluationResult evaluation = eligibilityPolicy.evaluate(store, values);

        final FbrDocument document = new FbrDocument();
        document.setId(intentId); // deterministic canonical ID matching intent UUID
        document.setStore(store);
        document.setIntent(intent);
        document.setSourceKind(FbrSourceKind.valueOf((String) values.get("source_kind")));
        document.setSale(intent.getSale());
        document.setPurchaseId((UUID) values.get("purchase_id"));
        document.setReturnId((UUID) values.get("return_id"));
        document.setOriginTerminalId((String) values.get("origin_terminal_id"));
        document.setOriginalActor(intent.getOriginalActor());
        document.setSourceSnapshotJson((String) values.get("source_snapshot_json"));
        document.setSourceHash(sourceHash);
        document.setSnapshotSchemaVersion(values.get("snapshot_schema_version") instanceof Number n ? n.intValue() : 1);
        document.setPostingConfigJson((String) values.get("posting_config_json"));
        document.setContractProfile("FBR_DI_V1_12");
        document.setEligibility(evaluation.eligibility());
        document.setEnvironment(values.get("environment") != null ? (String) values.get("environment") : "SANDBOX");
        document.setTaxpayerIdentity((String) values.get("taxpayer_identity"));
        document.setState(evaluation.state());
        document.setStateVersion(1);
        document.setCreatedAt(OffsetDateTime.now());
        document.setUpdatedAt(OffsetDateTime.now());

        final FbrDocument savedDoc = documentRepository.save(document);
        log.info("Created canonical FbrDocument {} with state {} and eligibility {}",
                savedDoc.getId(), savedDoc.getState(), savedDoc.getEligibility());

        // Enqueue exactly one initial submission job if eligible
        if (evaluation.eligibility() == FbrEligibility.REPORTABLE && evaluation.state() == FbrDocumentState.READY) {
            enqueueInitialSubmissionJob(store, savedDoc, intent);
        } else {
            log.info("Document {} not eligible for immediate submission ({}), no job enqueued",
                    savedDoc.getId(), evaluation.reason());
        }

        return savedDoc;
    }

    @Transactional
    public FbrDocument createReversalDocument(
            final Sale sale,
            final FbrDocument originalDoc,
            final String voidReason,
            final User actor,
            final UUID businessOperationId) {

        final Store store = originalDoc.getStore();
        final UUID reversalId = UUID.randomUUID();
        final UUID opId = businessOperationId != null ? businessOperationId : UUID.randomUUID();

        // 1. Create and save FbrReportingIntent for SALE_VOID
        final FbrReportingIntent intent = new FbrReportingIntent();
        intent.setId(reversalId);
        intent.setStore(store);
        intent.setSourceKind(FbrSourceKind.SALE_VOID);
        intent.setSale(sale);
        intent.setOriginTerminalId(originalDoc.getOriginTerminalId());
        intent.setOriginalActor(actor);
        intent.setBusinessOperationId(opId);

        final String reversalSnapshot = buildReversalSnapshot(originalDoc, voidReason);
        intent.setSourceSnapshotJson(reversalSnapshot);
        intent.setSourceHash(computeSha256(reversalSnapshot));
        intent.setSnapshotSchemaVersion(originalDoc.getSnapshotSchemaVersion());
        intent.setPostingConfigJson(originalDoc.getPostingConfigJson());
        intent.setPostingConfigVersion(1);
        intent.setPostingDispatchGeneration(1L);
        intent.setEligibilityProposal("REPORTABLE");
        intent.setEligibilityReason("Reversal Credit/Debit Note for accepted FBR invoice: " + originalDoc.getFbrInvoiceId());
        intent.setEnvironment(originalDoc.getEnvironment());
        intent.setTaxpayerIdentity(originalDoc.getTaxpayerIdentity());
        // Reversing an FBR-accepted invoice is itself a reporting obligation.
        intent.setReportingEnabled(true);
        intent.setCreatedAt(OffsetDateTime.now());
        final FbrReportingIntent savedIntent = intentRepository.save(intent);

        // 2. Create canonical FbrDocument for the reversal
        final FbrDocument reversalDoc = new FbrDocument();
        reversalDoc.setId(reversalId);
        reversalDoc.setStore(store);
        reversalDoc.setIntent(savedIntent);
        reversalDoc.setSourceKind(FbrSourceKind.SALE_VOID);
        reversalDoc.setSale(sale);
        reversalDoc.setOriginalDocument(originalDoc);
        reversalDoc.setOriginTerminalId(originalDoc.getOriginTerminalId());
        reversalDoc.setOriginalActor(actor);
        reversalDoc.setSourceSnapshotJson(reversalSnapshot);
        reversalDoc.setSourceHash(savedIntent.getSourceHash());
        reversalDoc.setSnapshotSchemaVersion(originalDoc.getSnapshotSchemaVersion());
        reversalDoc.setPostingConfigJson(originalDoc.getPostingConfigJson());
        reversalDoc.setContractProfile(originalDoc.getContractProfile());
        reversalDoc.setEligibility(FbrEligibility.REPORTABLE);
        reversalDoc.setEnvironment(originalDoc.getEnvironment());
        reversalDoc.setTaxpayerIdentity(originalDoc.getTaxpayerIdentity());
        reversalDoc.setState(FbrDocumentState.READY);
        reversalDoc.setStateVersion(1);
        reversalDoc.setCreatedAt(OffsetDateTime.now());
        reversalDoc.setUpdatedAt(OffsetDateTime.now());
        final FbrDocument savedDoc = documentRepository.save(reversalDoc);

        // 3. Enqueue initial submission job for the reversal
        enqueueInitialSubmissionJob(store, savedDoc, savedIntent);
        log.info("Created linked FBR reversal document {} for original accepted document {}",
                savedDoc.getId(), originalDoc.getId());
        return savedDoc;
    }

    @Transactional
    public void cancelUnacceptedDocument(final FbrDocument doc, final String reason) {
        if (doc.getState() == FbrDocumentState.ACCEPTED) {
            throw new IllegalStateException("A local void never cancels an accepted FBR invoice: reversal is required");
        }
        doc.setState(FbrDocumentState.CANCELLED_BEFORE_SEND);
        doc.setStateVersion(doc.getStateVersion() + 1);
        doc.setActionableError("Cancelled before send: " + reason);
        doc.setUpdatedAt(OffsetDateTime.now());
        documentRepository.save(doc);

        final List<FbrSubmissionJob> activeJobs = jobRepository.findByDocumentIdAndStatusIn(
                doc.getId(),
                List.of(FbrJobStatus.PENDING, FbrJobStatus.PAUSED)
        );
        for (final FbrSubmissionJob job : activeJobs) {
            job.setStatus(FbrJobStatus.CANCELLED);
            job.setFinishedAt(OffsetDateTime.now());
            job.setBlockedReason("Cancelled before send: " + reason);
            jobRepository.save(job);
        }
        log.info("Cancelled unaccepted FBR document {} and {} pending jobs", doc.getId(), activeJobs.size());
    }

    private String buildReversalSnapshot(final FbrDocument originalDoc, final String voidReason) {
        try {
            final JsonNode root = objectMapper.readTree(originalDoc.getSourceSnapshotJson());
            final ObjectNode copy = root.deepCopy();
            copy.put("reversalOfFbrInvoiceId", originalDoc.getFbrInvoiceId());
            copy.put("voidReason", voidReason);
            copy.put("invoiceType", "Debit Note");
            return objectMapper.writeValueAsString(copy);
        } catch (final Exception e) {
            return originalDoc.getSourceSnapshotJson();
        }
    }

    private static String computeSha256(final String text) {
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            final byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            final StringBuilder hex = new StringBuilder();
            for (final byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (final Exception e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }

    private void enqueueInitialSubmissionJob(final Store store, final FbrDocument document, final FbrReportingIntent intent) {
        final Optional<FbrSubmissionJob> existingJob = jobRepository.findByInitialIntentId(intent.getId());
        if (existingJob.isPresent()) {
            log.info("Initial submission job already enqueued for intent {}", intent.getId());
            return;
        }

        final FbrSubmissionJob job = new FbrSubmissionJob();
        job.setId(UUID.randomUUID());
        job.setStore(store);
        job.setDocument(document);
        job.setTrigger(FbrJobTrigger.INITIAL);
        job.setInitialIntent(intent);
        job.setStatus(FbrJobStatus.PENDING);
        job.setExpectedState(FbrDocumentState.READY);
        job.setExpectedStateVersion(1);
        job.setDispatchGeneration(intent.getPostingDispatchGeneration() != null ? intent.getPostingDispatchGeneration() : 1L);
        job.setCreatedAt(OffsetDateTime.now());

        jobRepository.save(job);
        eventPublisher.publishEvent(new FbrJobQueuedEvent(job.getId()));
        log.info("Enqueued initial submission job {} for document {}", job.getId(), document.getId());
    }

}
