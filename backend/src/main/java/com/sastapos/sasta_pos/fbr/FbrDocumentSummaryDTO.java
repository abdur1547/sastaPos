package com.sastapos.sasta_pos.fbr;

import java.time.OffsetDateTime;
import java.util.UUID;

public record FbrDocumentSummaryDTO(
        UUID id,
        UUID saleId,
        FbrSourceKind sourceKind,
        FbrEligibility eligibility,
        FbrDocumentState state,
        Integer stateVersion,
        String fbrInvoiceId,
        OffsetDateTime acceptedAt,
        String actionableError,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static FbrDocumentSummaryDTO from(final FbrDocument doc) {
        return new FbrDocumentSummaryDTO(
                doc.getId(),
                doc.getSale() != null ? doc.getSale().getId() : null,
                doc.getSourceKind(),
                doc.getEligibility(),
                doc.getState(),
                doc.getStateVersion(),
                doc.getFbrInvoiceId(),
                doc.getAcceptedAt(),
                doc.getActionableError(),
                doc.getCreatedAt(),
                doc.getUpdatedAt()
        );
    }
}

