package com.sastapos.sasta_pos.report;

import com.sastapos.sasta_pos.sale.SaleType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SalesReportDTO(
        StoreHeaderDTO store,
        LocalDate fromDate,
        LocalDate toDate,
        OffsetDateTime generatedAt,
        Map<String, String> appliedFilters,
        SalesReportSummaryDTO summary,
        List<SaleReportItemDTO> sales,
        List<RefundReportItemDTO> refunds
) {
    public record StoreHeaderDTO(
            String name,
            String ntn,
            String strn,
            String address,
            String currencyCode,
            String timezone
    ) {}

    public record SalesReportSummaryDTO(
            long totalSalesCount,
            long totalItemsCount,
            BigDecimal totalTaxableAmount,
            BigDecimal totalDiscount,
            BigDecimal totalTax,
            BigDecimal totalSalesAmount,
            BigDecimal cashCollected,
            BigDecimal bankCollected,
            BigDecimal creditAdded
    ) {}

    public record SaleReportItemDTO(
            int index,
            UUID id,
            String invoiceNumber,
            LocalDateTime soldAt,
            String customerName,
            String cashierName,
            SaleType saleType,
            BigDecimal totalAmount,
            BigDecimal totalPaid,
            BigDecimal remaining,
            List<SaleLineItemDTO> items
    ) {}

    public record SaleLineItemDTO(
            String pctCode,
            String productName,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discountAmount,
            BigDecimal taxRate,
            BigDecimal taxableAmount,
            BigDecimal taxAmount,
            BigDecimal lineTotal
    ) {}

    public record RefundReportItemDTO(
            UUID id,
            String originalInvoiceNumber,
            LocalDateTime eventDate,
            String customerName,
            String reason,
            BigDecimal amount,
            String type
    ) {}
}

