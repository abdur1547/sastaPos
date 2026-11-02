package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.util.ForbiddenException;
import com.sastapos.sasta_pos.util.NotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(value = "/api/fbr", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "FBR Integration", description = "Authoritative FBR document lifecycle, manual send/retry, reversal gates, and receipt addenda")
@SecurityRequirement(name = "bearerAuth")
public class FbrResource {

    private final FbrActionCommandService actionCommandService;
    private final FbrReceiptService receiptService;
    private final FbrDocumentRepository documentRepository;

    @PostMapping("/documents/{id}/actions")
    @Operation(summary = "Execute idempotent action command (SEND, RETRY, VOID_PREPARE, VOID_ABORT, RECONCILE)",
            description = "Enforces optimistic locking (expectedStateVersion), idempotency by commandId, role permissions, and lifecycle rules.")
    @ApiResponse(responseCode = "202", description = "Command accepted / queued")
    @ApiResponse(responseCode = "400", description = "Invalid request or action")
    @ApiResponse(responseCode = "403", description = "Role not authorized for this action")
    @ApiResponse(responseCode = "404", description = "Document not found")
    @ApiResponse(responseCode = "409", description = "State conflict or version mismatch")
    public ResponseEntity<FbrActionCommandResponse> executeCommand(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID id,
            @Valid @RequestBody final FbrActionCommandRequest request) {

        final FbrActionCommandResponse response = actionCommandService.executeCommand(user, id, request);
        if (response.receiptStatus() == FbrReceiptStatus.STALE_VERSION) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping("/actions/{commandId}")
    @Operation(summary = "Get action command receipt and execution status",
            description = "Returns the durable server receipt for an uploaded or executed action command.")
    @ApiResponse(responseCode = "200", description = "Receipt found")
    @ApiResponse(responseCode = "404", description = "Command not found")
    public ResponseEntity<FbrActionCommandResponse> getCommandReceipt(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID commandId) {

        return ResponseEntity.ok(actionCommandService.getCommandReceipt(user, commandId));
    }

    @GetMapping("/sales/{saleId}/receipt-addendum")
    @Operation(summary = "Generate official or provisional FBR receipt addendum",
            description = "Provides official FBR invoice number and compliant QR code if accepted; marks provisional if offline or unaccepted.")
    @ApiResponse(responseCode = "200", description = "Receipt addendum generated")
    @ApiResponse(responseCode = "404", description = "Sale not found")
    public ResponseEntity<FbrReceiptAddendumDTO> getReceiptAddendum(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID saleId) {

        if (user.getStore() == null) {
            throw new ForbiddenException("Authenticated user has no associated store");
        }
        return ResponseEntity.ok(receiptService.generateReceiptAddendum(user.getStore().getId(), saleId));
    }

    @GetMapping("/documents/{id}")
    @Operation(summary = "Get canonical FBR document safe summary",
            description = "Exposes safe allowlisted status, invoice ID, and diagnostics without exposing secrets or raw exchange payloads.")
    @ApiResponse(responseCode = "200", description = "Document found")
    @ApiResponse(responseCode = "404", description = "Document not found")
    public ResponseEntity<FbrDocumentSummaryDTO> getDocument(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID id) {

        if (user.getStore() == null) {
            throw new ForbiddenException("Authenticated user has no associated store");
        }
        final FbrDocument doc = documentRepository.findByIdAndStoreId(id, user.getStore().getId())
                .orElseThrow(() -> new NotFoundException("FbrDocument not found: " + id));
        return ResponseEntity.ok(FbrDocumentSummaryDTO.from(doc));
    }

    @GetMapping("/documents")
    @Operation(summary = "List canonical FBR document summaries for the store")
    @ApiResponse(responseCode = "200", description = "List of document summaries")
    public ResponseEntity<List<FbrDocumentSummaryDTO>> listDocuments(
            @AuthenticationPrincipal final User user) {

        if (user.getStore() == null) {
            throw new ForbiddenException("Authenticated user has no associated store");
        }
        final List<FbrDocument> docs = documentRepository.findByStoreIdOrderByCreatedAtDesc(user.getStore().getId());
        return ResponseEntity.ok(docs.stream().map(FbrDocumentSummaryDTO::from).toList());
    }

}
