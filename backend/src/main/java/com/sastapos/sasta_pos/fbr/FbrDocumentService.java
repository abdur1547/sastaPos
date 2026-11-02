package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.util.NotFoundException;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Maps uploaded reporting intents to canonical fbr_documents and enqueues initial submission jobs.
 * Enforces exactly one initial job per intent and guarantees idempotency on duplicate uploads.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FbrDocumentService {

    private final FbrReportingIntentRepository intentRepository;
    private final FbrDocumentRepository documentRepository;
    private final FbrSubmissionJobRepository jobRepository;
    private final StoreRepository storeRepository;
    private final FbrEligibilityPolicy eligibilityPolicy;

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
        log.info("Enqueued initial submission job {} for document {}", job.getId(), document.getId());
    }

}
