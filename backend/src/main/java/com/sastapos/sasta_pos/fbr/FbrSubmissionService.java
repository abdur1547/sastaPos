package com.sastapos.sasta_pos.fbr;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Authoritative transactional boundary for FBR job preparation, attempt start logging,
 * and result recording. Ensures database transactions never span external HTTP calls.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FbrSubmissionService {

    private final FbrSubmissionJobRepository jobRepository;
    private final FbrDocumentRepository documentRepository;
    private final FbrApiExchangeRepository exchangeRepository;
    private final FbrCredentialVault credentialVault;
    private final FbrRequestMapper requestMapper;
    private final FbrResponseMapper responseMapper;
    private final FbrProperties properties;

    public record ClaimedAttempt(
            UUID jobId,
            UUID documentId,
            UUID exchangeId,
            String targetUrl,
            String bearerToken,
            String requestBodyText,
            int expectedItemCount
    ) {
    }

    @Transactional
    public Optional<ClaimedAttempt> claimAndPrepareAttempt(final UUID jobId) {
        final Optional<FbrSubmissionJob> jobOpt = jobRepository.findPendingJobForUpdate(jobId);
        if (jobOpt.isEmpty()) {
            log.debug("Job {} is no longer in PENDING state or already claimed", jobId);
            return Optional.empty();
        }

        final FbrSubmissionJob job = jobOpt.get();
        final FbrDocument document = documentRepository.findById(job.getDocument().getId())
                .orElseThrow(() -> new IllegalStateException("FbrDocument not found for job: " + jobId));

        // Gate check: verify document is READY
        if (document.getState() != FbrDocumentState.READY) {
            log.warn("Document {} is in state {}, cannot dispatch. Pausing job {}",
                    document.getId(), document.getState(), jobId);
            job.setStatus(FbrJobStatus.PAUSED);
            job.setBlockedReason("Document state is " + document.getState() + ", expected READY");
            jobRepository.save(job);
            return Optional.empty();
        }

        // Gate check: the reporting_enabled flag saved with the sale at checkout is the only switch.
        // Pausing later does not hold back sales made while reporting was on.
        final String reportingBlock = reportingBlockReason(document);
        if (reportingBlock != null) {
            log.info("Not dispatching document {}: {}. Pausing job {}", document.getId(), reportingBlock, jobId);
            job.setStatus(FbrJobStatus.PAUSED);
            job.setBlockedReason(reportingBlock);
            jobRepository.save(job);
            return Optional.empty();
        }

        // Determine destination target URL
        final boolean isSandbox = "SANDBOX".equalsIgnoreCase(document.getEnvironment());
        final String path = isSandbox
                ? properties.getApi().getSandboxSubmitPath()
                : properties.getApi().getProductionSubmitPath();
        final String targetUrl = properties.getApi().getBaseUrl().replaceAll("/+$", "") + path;

        // Resolve encrypted bearer token from vault
        final Optional<String> tokenOpt = credentialVault.resolveBearerToken(
                document.getStore().getId(),
                document.getTaxpayerIdentity(),
                document.getEnvironment()
        );

        if (tokenOpt.isEmpty()) {
            final String reason = "Missing active FBR bearer credential in vault for taxpayer " + document.getTaxpayerIdentity();
            log.warn("Cannot dispatch document {}: {}", document.getId(), reason);

            document.setState(FbrDocumentState.NEEDS_ATTENTION);
            document.setStateVersion(document.getStateVersion() + 1);
            document.setActionableError(reason);
            document.setUpdatedAt(OffsetDateTime.now());
            documentRepository.save(document);

            job.setStatus(FbrJobStatus.PAUSED);
            job.setBlockedReason(reason);
            jobRepository.save(job);
            return Optional.empty();
        }

        final String bearerToken = tokenOpt.get();
        final Optional<FbrCredentialBinding> bindingOpt = credentialVault.getActiveBinding(
                document.getStore().getId(),
                document.getTaxpayerIdentity(),
                document.getEnvironment()
        );

        // Map canonical document to exact DI v1.12 wire format
        final FbrRequestMapper.MappedRequest mapped = requestMapper.mapToWireFormat(document);

        // Transition document state to SENDING
        document.setState(FbrDocumentState.SENDING);
        document.setStateVersion(document.getStateVersion() + 1);
        document.setUpdatedAt(OffsetDateTime.now());
        documentRepository.save(document);

        // Mark job as STARTED
        job.setStatus(FbrJobStatus.STARTED);
        job.setWorkerId("spring-outbox-worker");
        job.setClaimToken(UUID.randomUUID().toString());
        job.setClaimedAt(OffsetDateTime.now());
        jobRepository.save(job);

        // Persist immutable attempt start in fbr_api_exchanges before I/O
        final FbrApiExchange exchange = new FbrApiExchange();
        exchange.setId(UUID.randomUUID());
        exchange.setStore(document.getStore());
        exchange.setDocument(document);
        exchange.setJob(job);
        exchange.setCommandId(job.getCommandId());
        exchange.setOperationKind("SUBMIT");
        exchange.setEnvironment(document.getEnvironment());
        exchange.setTaxpayerIdentity(document.getTaxpayerIdentity());
        exchange.setMethod("POST");
        exchange.setSanitizedUrl(targetUrl);
        exchange.setSanitizedRequestHeaders("Content-Type: application/json; Accept: application/json; Authorization: Bearer [REDACTED]");
        exchange.setRequestBodyText(mapped.requestBodyText());
        exchange.setRequestHash(mapped.requestHash());
        bindingOpt.ifPresent(exchange::setCredentialBinding);
        exchange.setCredentialVersion(bindingOpt.map(FbrCredentialBinding::getCredentialVersion).orElse(1));
        exchange.setStartedAt(OffsetDateTime.now());

        final FbrApiExchange savedExchange = exchangeRepository.save(exchange);

        final int expectedItemCount = mapped.requestObject().items() != null ? mapped.requestObject().items().size() : 0;

        return Optional.of(new ClaimedAttempt(
                job.getId(),
                document.getId(),
                savedExchange.getId(),
                targetUrl,
                bearerToken,
                mapped.requestBodyText(),
                expectedItemCount
        ));
    }

    @Transactional
    public void recordAttemptOutcome(
            final UUID exchangeId,
            final UUID documentId,
            final UUID jobId,
            final FbrTransport.TransportResult transportResult,
            final int expectedItemCount) {

        final FbrApiExchange exchange = exchangeRepository.findById(exchangeId)
                .orElseThrow(() -> new IllegalStateException("FbrApiExchange not found: " + exchangeId));
        final FbrDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> new IllegalStateException("FbrDocument not found: " + documentId));
        final FbrSubmissionJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new IllegalStateException("FbrSubmissionJob not found: " + jobId));

        // Strictly map response
        final FbrResponseMapper.MappedResponse mappedResponse = responseMapper.mapResponse(
                transportResult.statusCode(),
                transportResult.responseBody(),
                expectedItemCount
        );

        // 1. Durably record raw exchange audit
        exchange.setFinishedAt(OffsetDateTime.now());
        exchange.setTransportCertainty(transportResult.transportCertainty());
        exchange.setHttpStatus(transportResult.statusCode() > 0 ? transportResult.statusCode() : null);
        exchange.setSanitizedResponseHeaders(transportResult.responseHeaders());
        exchange.setResponseBodyText(transportResult.responseBody());
        exchange.setTransportErrorCode(transportResult.errorCode());
        exchange.setTransportErrorDetail(transportResult.errorDetail());
        exchange.setOutcome(mappedResponse.outcome().name());
        exchange.setFbrInvoiceId(mappedResponse.fbrInvoiceId());
        exchange.setFbrDatedRaw(mappedResponse.fbrDatedRaw());
        exchange.setNormalizedErrorsJson(mappedResponse.normalizedErrorsJson());
        exchange.setItemResultsJson(mappedResponse.itemResultsJson());
        exchangeRepository.save(exchange);

        // 2. Durably update canonical document status (safe projection replicated to desktop SQLite)
        document.setState(mappedResponse.outcome());
        document.setStateVersion(document.getStateVersion() + 1);
        document.setFbrInvoiceId(mappedResponse.fbrInvoiceId());
        document.setFbrDatedRaw(mappedResponse.fbrDatedRaw());
        if (mappedResponse.outcome() == FbrDocumentState.ACCEPTED) {
            document.setAcceptedAt(OffsetDateTime.now());
            document.setActionableError(null);
        } else {
            document.setActionableError(mappedResponse.actionableErrorMessage());
        }
        document.setUpdatedAt(OffsetDateTime.now());
        documentRepository.save(document);

        // 3. Mark job FINISHED (no automatic retry)
        job.setStatus(FbrJobStatus.FINISHED);
        job.setFinishedAt(OffsetDateTime.now());
        if (mappedResponse.outcome() != FbrDocumentState.ACCEPTED) {
            job.setBlockedReason(mappedResponse.actionableErrorMessage());
        }
        jobRepository.save(job);

        log.info("Finished FBR submission for document {}: outcome={}, invoiceNumber={}",
                documentId, mappedResponse.outcome(), mappedResponse.fbrInvoiceId());
    }

    /** Why a document must never be sent, or {@code null} when it may be sent. */
    private static String reportingBlockReason(final FbrDocument document) {
        final FbrReportingIntent intent = document.getIntent();
        if (intent == null || !Boolean.TRUE.equals(intent.getReportingEnabled())) {
            return "Sale was recorded while FBR reporting was off; it is never sent to FBR";
        }
        return null;
    }

}
