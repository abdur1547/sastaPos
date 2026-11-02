package com.sastapos.sasta_pos.fbr;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRole;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.util.ConflictException;
import com.sastapos.sasta_pos.util.ForbiddenException;
import com.sastapos.sasta_pos.util.NotFoundException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for idempotent command handling on FBR reporting documents.
 * Implements UC 14d, UC 14e, and Section 6.4 of the FBR integration plan.
 *
 * Guarantees:
 * 1. Strict idempotency: same command ID with identical payload returns the existing receipt.
 * 2. Optimistic concurrency control (CAS) via expectedStateVersion.
 * 3. Prevention of automatic retries; manual Send/Retry only.
 * 4. FBR Void/Reversal gate reservations (VOID_PREPARE, VOID_ABORT).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FbrActionCommandService {

    private final FbrActionCommandRepository commandRepository;
    private final FbrDocumentRepository documentRepository;
    private final FbrSubmissionJobRepository jobRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Transactional
    public FbrActionCommandResponse executeCommand(
            final User user,
            final UUID documentId,
            final FbrActionCommandRequest request) {

        final Store store = user.getStore();
        if (store == null) {
            throw new ForbiddenException("Authenticated user has no associated store");
        }

        // 1. Idempotency Check: check if command was already processed
        final String payloadJson = serializePayload(request);
        final String payloadHash = computeSha256(payloadJson);

        final Optional<FbrActionCommand> existingOpt = commandRepository.findByIdAndStoreId(request.commandId(), store.getId());
        if (existingOpt.isPresent()) {
            final FbrActionCommand existing = existingOpt.get();
            if (existing.getPayloadHash() != null && !existing.getPayloadHash().equals(payloadHash)) {
                throw new ConflictException("Command already exists with a different payload: " + request.commandId());
            }
            log.info("Idempotent replay of FBR action command {}", request.commandId());
            return toResponse(existing);
        }

        // 2. Fetch target document
        final FbrDocument document = documentRepository.findByIdAndStoreId(documentId, store.getId())
                .orElseThrow(() -> new NotFoundException("FbrDocument not found: " + documentId));

        // 3. Optimistic Concurrency Control (Version Check)
        if (request.expectedStateVersion() != null && !request.expectedStateVersion().equals(document.getStateVersion())) {
            final FbrActionCommand staleCommand = createBaseCommand(request, store, document, user, payloadJson, payloadHash);
            staleCommand.setReceiptStatus(FbrReceiptStatus.STALE_VERSION);
            staleCommand.setReceiptCode("VERSION_MISMATCH");
            staleCommand.setReceiptMessage("Document state version mismatch: expected "
                    + request.expectedStateVersion() + ", but found " + document.getStateVersion());
            staleCommand.setProcessedAt(OffsetDateTime.now());
            final FbrActionCommand saved = commandRepository.save(staleCommand);
            return toResponse(saved);
        }

        // 4. Role Authorization
        if (request.action() == FbrAction.VOID_PREPARE || request.action() == FbrAction.VOID_ABORT || request.action() == FbrAction.RECONCILE) {
            if (user.getRole() != UserRole.OWNER && user.getRole() != UserRole.GLOBAL_ADMIN) {
                throw new ForbiddenException("Only store OWNER may perform action: " + request.action());
            }
        } else if (request.action() == FbrAction.SEND || request.action() == FbrAction.RETRY) {
            if (user.getRole() != UserRole.OWNER && user.getRole() != UserRole.CASHIER && user.getRole() != UserRole.GLOBAL_ADMIN) {
                throw new ForbiddenException("User role not authorized for action: " + request.action());
            }
        }

        final FbrActionCommand command = createBaseCommand(request, store, document, user, payloadJson, payloadHash);

        // 5. Execute Action
        switch (request.action()) {
            case SEND -> handleSend(document, command);
            case RETRY -> handleRetry(document, command, request.reason());
            case VOID_PREPARE -> handleVoidPrepare(document, command, request.businessOperationId());
            case VOID_ABORT -> handleVoidAbort(document, command);
            case RECONCILE -> handleReconcile(document, command, request);
            default -> throw new BadRequestException("Unsupported FBR action: " + request.action());
        }

        final FbrActionCommand saved = commandRepository.save(command);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public FbrActionCommandResponse getCommandReceipt(final User user, final UUID commandId) {
        final Store store = user.getStore();
        if (store == null) {
            throw new ForbiddenException("Authenticated user has no associated store");
        }
        final FbrActionCommand command = commandRepository.findByIdAndStoreId(commandId, store.getId())
                .orElseThrow(() -> new NotFoundException("FbrActionCommand not found: " + commandId));
        return toResponse(command);
    }

    private void handleSend(final FbrDocument document, final FbrActionCommand command) {
        if (document.getState() == FbrDocumentState.ACCEPTED) {
            throw new ConflictException("Invoice is already accepted by FBR (ID: " + document.getFbrInvoiceId() + ")");
        }
        if (document.getState() == FbrDocumentState.SENDING) {
            throw new ConflictException("FBR submission is currently in-flight");
        }
        if (document.getState() == FbrDocumentState.OUTCOME_UNKNOWN) {
            throw new ConflictException("Document delivery outcome is unknown; reconciliation is required before sending");
        }

        // Transition document to READY
        document.setState(FbrDocumentState.READY);
        document.setStateVersion(document.getStateVersion() + 1);
        document.setActionableError(null);
        document.setUpdatedAt(OffsetDateTime.now());
        documentRepository.save(document);

        // Create new submission job with MANUAL_SEND trigger
        final FbrSubmissionJob job = new FbrSubmissionJob();
        job.setId(UUID.randomUUID());
        job.setStore(document.getStore());
        job.setDocument(document);
        job.setTrigger(FbrJobTrigger.MANUAL_SEND);
        job.setCommandId(command.getId());
        job.setStatus(FbrJobStatus.PENDING);
        job.setExpectedState(FbrDocumentState.READY);
        job.setExpectedStateVersion(document.getStateVersion());
        job.setDispatchGeneration(1L);
        job.setCreatedAt(OffsetDateTime.now());
        final FbrSubmissionJob savedJob = jobRepository.save(job);

        // Update command receipt
        command.setReceiptStatus(FbrReceiptStatus.ACCEPTED);
        command.setReceiptCode("SUCCESS");
        command.setReceiptMessage("Manual send job queued");
        command.setResultStateVersion(document.getStateVersion());
        command.setResultJob(savedJob);
        command.setProcessedAt(OffsetDateTime.now());
    }

    private void handleRetry(final FbrDocument document, final FbrActionCommand command, final String reason) {
        if (document.getState() == FbrDocumentState.ACCEPTED) {
            throw new ConflictException("Invoice is already accepted by FBR (ID: " + document.getFbrInvoiceId() + ")");
        }
        if (document.getState() == FbrDocumentState.SENDING) {
            throw new ConflictException("FBR submission is currently in-flight");
        }
        if (document.getState() == FbrDocumentState.OUTCOME_UNKNOWN) {
            throw new ConflictException("Document delivery outcome is unknown; reconciliation with IRIS is required before resending");
        }
        if (document.getState() != FbrDocumentState.FAILED_NOT_SENT
                && document.getState() != FbrDocumentState.REJECTED
                && document.getState() != FbrDocumentState.NEEDS_ATTENTION) {
            throw new ConflictException("Document is in state " + document.getState() + ", not eligible for retry");
        }

        // Transition document to READY
        document.setState(FbrDocumentState.READY);
        document.setStateVersion(document.getStateVersion() + 1);
        document.setActionableError(null);
        document.setUpdatedAt(OffsetDateTime.now());
        documentRepository.save(document);

        // Create new submission job with MANUAL_RETRY trigger
        final FbrSubmissionJob job = new FbrSubmissionJob();
        job.setId(UUID.randomUUID());
        job.setStore(document.getStore());
        job.setDocument(document);
        job.setTrigger(FbrJobTrigger.MANUAL_RETRY);
        job.setCommandId(command.getId());
        job.setStatus(FbrJobStatus.PENDING);
        job.setExpectedState(FbrDocumentState.READY);
        job.setExpectedStateVersion(document.getStateVersion());
        job.setDispatchGeneration(1L);
        job.setCreatedAt(OffsetDateTime.now());
        final FbrSubmissionJob savedJob = jobRepository.save(job);

        // Update command receipt
        command.setReceiptStatus(FbrReceiptStatus.ACCEPTED);
        command.setReceiptCode("SUCCESS");
        command.setReceiptMessage("Manual retry job queued: " + (reason != null ? reason : ""));
        command.setResultStateVersion(document.getStateVersion());
        command.setResultJob(savedJob);
        command.setProcessedAt(OffsetDateTime.now());
    }

    private void handleVoidPrepare(final FbrDocument document, final FbrActionCommand command, final UUID businessOperationId) {
        if (document.getState() == FbrDocumentState.SENDING || document.getState() == FbrDocumentState.OUTCOME_UNKNOWN) {
            throw new ConflictException("Cannot void sale while FBR reporting is in "
                    + document.getState() + " state; reconciliation is required first");
        }

        // Verify no active reservation already exists
        final List<FbrActionCommand> activeReservations = commandRepository.findByDocumentIdAndReservationStatus(
                document.getId(), FbrReservationStatus.ACTIVE);
        if (!activeReservations.isEmpty()) {
            throw new ConflictException("An active void reservation already exists for document " + document.getId());
        }

        final UUID reservationId = UUID.randomUUID();
        command.setReservationId(reservationId);
        command.setReservedDocumentVersion(document.getStateVersion());
        command.setReservedOperationId(businessOperationId != null ? businessOperationId : UUID.randomUUID());
        command.setReservationStatus(FbrReservationStatus.ACTIVE);
        command.setReceiptStatus(FbrReceiptStatus.RESERVED);

        if (document.getState() == FbrDocumentState.ACCEPTED) {
            command.setReceiptCode("REVERSAL_REQUIRED");
            command.setReceiptMessage("Online reservation issued. Verified FBR Credit Note reversal will be generated on sale void.");
        } else {
            command.setReceiptCode("CANCEL_BEFORE_SEND");
            command.setReceiptMessage("Online reservation issued. Unaccepted FBR document will be cancelled before send on sale void.");
        }
        command.setProcessedAt(OffsetDateTime.now());
    }

    private void handleVoidAbort(final FbrDocument document, final FbrActionCommand command) {
        final List<FbrActionCommand> activeReservations = commandRepository.findByDocumentIdAndReservationStatus(
                document.getId(), FbrReservationStatus.ACTIVE);
        if (activeReservations.isEmpty()) {
            throw new NotFoundException("No active void reservation found for document " + document.getId());
        }

        for (final FbrActionCommand active : activeReservations) {
            active.setReservationStatus(FbrReservationStatus.ABORTED);
            commandRepository.save(active);
        }

        command.setReceiptStatus(FbrReceiptStatus.COMPLETED);
        command.setReceiptCode("ABORTED");
        command.setReceiptMessage("Active void reservation(s) aborted");
        command.setProcessedAt(OffsetDateTime.now());
    }

    private void handleReconcile(final FbrDocument document, final FbrActionCommand command, final FbrActionCommandRequest request) {
        if (document.getState() != FbrDocumentState.OUTCOME_UNKNOWN) {
            throw new BadRequestException("Reconciliation is only applicable to documents in OUTCOME_UNKNOWN state");
        }

        final String confirmedFbrInvoiceId = request.payload() != null ? (String) request.payload().get("confirmedFbrInvoiceId") : null;
        final Boolean confirmedNotRegistered = request.payload() != null ? (Boolean) request.payload().get("confirmedNotRegistered") : null;

        if (confirmedFbrInvoiceId != null && !confirmedFbrInvoiceId.isBlank()) {
            document.setState(FbrDocumentState.ACCEPTED);
            document.setFbrInvoiceId(confirmedFbrInvoiceId.trim());
            document.setAcceptedAt(OffsetDateTime.now());
            document.setActionableError(null);
            command.setReceiptMessage("Reconciled as ACCEPTED with confirmed FBR invoice: " + confirmedFbrInvoiceId);
        } else if (Boolean.TRUE.equals(confirmedNotRegistered)) {
            document.setState(FbrDocumentState.REJECTED);
            document.setActionableError("Confirmed not registered by IRIS reconciliation: " + request.reason());
            command.setReceiptMessage("Reconciled as REJECTED with confirmed IRIS non-registration");
        } else {
            throw new BadRequestException("Reconciliation requires either confirmedFbrInvoiceId or confirmedNotRegistered=true");
        }

        document.setStateVersion(document.getStateVersion() + 1);
        document.setUpdatedAt(OffsetDateTime.now());
        documentRepository.save(document);

        command.setReceiptStatus(FbrReceiptStatus.COMPLETED);
        command.setReceiptCode("RECONCILED");
        command.setResultStateVersion(document.getStateVersion());
        command.setProcessedAt(OffsetDateTime.now());
    }

    private FbrActionCommand createBaseCommand(
            final FbrActionCommandRequest request,
            final Store store,
            final FbrDocument document,
            final User user,
            final String payloadJson,
            final String payloadHash) {

        final FbrActionCommand command = new FbrActionCommand();
        command.setId(request.commandId());
        command.setStore(store);
        command.setDocument(document);
        command.setAction(request.action());
        command.setExpectedStateVersion(request.expectedStateVersion());
        command.setTargetAttemptId(request.targetAttemptId());
        command.setPayloadJson(payloadJson);
        command.setPayloadHash(payloadHash);
        command.setReason(request.reason());
        command.setActor(user);
        command.setBusinessOperationId(request.businessOperationId());
        command.setCreatedAt(OffsetDateTime.now());
        command.setReceiptStatus(FbrReceiptStatus.QUEUED);
        return command;
    }

    private String serializePayload(final FbrActionCommandRequest request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (final Exception e) {
            return request.commandId().toString() + ":" + request.action().name();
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

    private FbrActionCommandResponse toResponse(final FbrActionCommand command) {
        return new FbrActionCommandResponse(
                command.getId(),
                command.getDocument() != null ? command.getDocument().getId() : null,
                command.getAction(),
                command.getReceiptStatus(),
                command.getReceiptCode(),
                command.getReceiptMessage(),
                command.getResultStateVersion(),
                command.getResultJob() != null ? command.getResultJob().getId() : null,
                command.getReservationId(),
                command.getReservationStatus(),
                command.getProcessedAt()
        );
    }

}
