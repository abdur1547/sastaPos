package com.sastapos.sasta_pos.fbr;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Transactional Outbox Worker for FBR Digital Invoicing.
 * Implements UC 14c and Section 6.3/6.7 of the FBR integration plan.
 *
 * Guarantees:
 * 1. Row-level database locking (FOR UPDATE SKIP LOCKED) prevents double dispatch across replicas.
 * 2. Immutable attempt start is committed in PostgreSQL before any HTTP I/O.
 * 3. Zero transactions are held open across the external network call.
 * 4. Raw request bodies, bearer tokens, and full provider responses are kept backend-only.
 * 5. Strictly zero automatic retries on failure, rejection, or delivery uncertainty.
 * 6. Crash recovery sweeps orphaned STARTED jobs and transitions them to OUTCOME_UNKNOWN without resending.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FbrOutboxWorker {

    private final FbrSubmissionJobRepository jobRepository;
    private final FbrDocumentRepository documentRepository;
    private final FbrApiExchangeRepository exchangeRepository;
    private final FbrSubmissionService submissionService;
    private final FbrTransport transport;
    private final FbrProperties properties;
    private final ExecutorService immediateDispatch = Executors.newSingleThreadExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "fbr-immediate-dispatch");
        thread.setDaemon(true);
        return thread;
    });

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        if (!properties.getOutbox().isEnabled()) {
            return;
        }
        recoverOrphanedJobs();
    }

    /**
     * Implements Section 6.7(6) and Section 11 crash recovery drill:
     * Sweeps orphaned STARTED jobs from a prior crash or lost worker lease.
     * Marks them OUTCOME_UNKNOWN with an explicit diagnostic event and zero automatic resends.
     */
    @Transactional
    public int recoverOrphanedJobs() {
        final List<FbrSubmissionJob> orphanedJobs = jobRepository.findByStatus(FbrJobStatus.STARTED);
        if (orphanedJobs.isEmpty()) {
            return 0;
        }

        log.warn("Found {} orphaned STARTED jobs from previous worker crash. Recovering as OUTCOME_UNKNOWN without auto-retry.",
                orphanedJobs.size());

        for (final FbrSubmissionJob job : orphanedJobs) {
            final FbrDocument doc = job.getDocument();
            if (doc != null && doc.getState() == FbrDocumentState.SENDING) {
                doc.setState(FbrDocumentState.OUTCOME_UNKNOWN);
                doc.setStateVersion(doc.getStateVersion() + 1);
                doc.setActionableError("Worker lost connection during send attempt; delivery outcome unknown. Requires explicit verification.");
                doc.setUpdatedAt(OffsetDateTime.now());
                documentRepository.save(doc);
            }

            final Optional<FbrApiExchange> exchangeOpt = exchangeRepository.findByJobId(job.getId());
            if (exchangeOpt.isPresent()) {
                final FbrApiExchange ex = exchangeOpt.get();
                if (ex.getFinishedAt() == null) {
                    ex.setFinishedAt(OffsetDateTime.now());
                    ex.setTransportCertainty("DELIVERY_UNKNOWN");
                    ex.setOutcome(FbrDocumentState.OUTCOME_UNKNOWN.name());
                    exchangeRepository.save(ex);
                }
            }

            job.setStatus(FbrJobStatus.FINISHED);
            job.setFinishedAt(OffsetDateTime.now());
            job.setBlockedReason("Recovered after worker crash; outcome unknown");
            jobRepository.save(job);
        }

        return orphanedJobs.size();
    }

    /**
     * Sends a newly queued job right after its upload commits instead of waiting for the next poll,
     * so a cashier waiting to print the FBR QR code gets it in seconds. Runs off the request thread;
     * job claiming (FOR UPDATE SKIP LOCKED) keeps it from racing the scheduled poll.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onJobQueued(final FbrJobQueuedEvent event) {
        if (!properties.getOutbox().isEnabled()) {
            return;
        }
        immediateDispatch.execute(() -> {
            try {
                processPendingJobs(properties.getOutbox().getBatchSize());
            } catch (final Exception e) {
                log.error("Immediate FBR dispatch after job {} failed: {}", event.jobId(), e.getMessage(), e);
            }
        });
    }

    @PreDestroy
    void shutdownImmediateDispatch() {
        immediateDispatch.shutdown();
    }

    @Scheduled(fixedDelayString = "${fbr.outbox.poll-interval-ms:5000}")
    public void scheduledPoll() {
        if (!properties.getOutbox().isEnabled()) {
            return;
        }
        processPendingJobs(properties.getOutbox().getBatchSize());
    }

    public int processPendingJobs(final int limit) {
        final List<FbrSubmissionJob> pendingJobs = jobRepository.claimPendingJobsForUpdate(limit);
        if (pendingJobs.isEmpty()) {
            return 0;
        }

        log.info("Claimed {} pending FBR submission jobs for execution", pendingJobs.size());
        int processed = 0;
        for (final FbrSubmissionJob job : pendingJobs) {
            try {
                final boolean executed = processSingleJob(job.getId());
                if (executed) {
                    processed++;
                }
            } catch (final Exception e) {
                log.error("Unhandled error processing FBR submission job {}: {}", job.getId(), e.getMessage(), e);
            }
        }
        return processed;
    }

    public boolean processSingleJob(final UUID jobId) {
        // Step 1: Claim and persist attempt start within an isolated transaction
        final Optional<FbrSubmissionService.ClaimedAttempt> attemptOpt = submissionService.claimAndPrepareAttempt(jobId);
        if (attemptOpt.isEmpty()) {
            return false;
        }

        final FbrSubmissionService.ClaimedAttempt attempt = attemptOpt.get();

        // Step 2: Execute single bounded HTTP POST completely OUTSIDE database transaction
        final Duration timeout = Duration.ofMillis(properties.getApi().getRequestTimeoutMs());
        final FbrTransport.TransportResult transportResult = transport.post(
                attempt.targetUrl(),
                attempt.bearerToken(),
                attempt.requestBodyText(),
                timeout
        );

        // Step 3: Record raw exchange result and update canonical state in a new isolated transaction
        submissionService.recordAttemptOutcome(
                attempt.exchangeId(),
                attempt.documentId(),
                attempt.jobId(),
                transportResult,
                attempt.expectedItemCount()
        );

        return true;
    }

}
