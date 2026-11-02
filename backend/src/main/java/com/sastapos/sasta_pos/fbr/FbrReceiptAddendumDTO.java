package com.sastapos.sasta_pos.fbr;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record FbrReceiptAddendumDTO(
        UUID saleId,
        String invoiceNumber,
        String fbrInvoiceId,
        String fbrStatus,
        boolean isProvisional,
        boolean isSandbox,
        String posStrn,
        String sellerNtn,
        String qrCodeData,
        String dated,
        BigDecimal totalAmount,
        BigDecimal taxAmount,
        List<String> addendumLines
) {
}

