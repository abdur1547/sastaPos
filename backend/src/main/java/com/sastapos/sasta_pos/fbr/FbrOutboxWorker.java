package com.sastapos.sasta_pos.fbr;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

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
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FbrOutboxWorker {

    private final FbrSubmissionJobRepository jobRepository;
    private final FbrSubmissionService submissionService;
    private final FbrTransport transport;
    private final FbrProperties properties;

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
