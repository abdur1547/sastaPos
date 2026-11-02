package com.sastapos.sasta_pos.fbr;

import java.time.OffsetDateTime;
import java.util.UUID;

public record FbrActionCommandResponse(
        UUID commandId,
        UUID documentId,
        FbrAction action,
        FbrReceiptStatus receiptStatus,
        String receiptCode,
        String receiptMessage,
        Integer resultStateVersion,
        UUID resultJobId,
        UUID reservationId,
        FbrReservationStatus reservationStatus,
        OffsetDateTime processedAt
) {
}

