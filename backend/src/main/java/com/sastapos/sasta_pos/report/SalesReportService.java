package com.sastapos.sasta_pos.report;

import com.sastapos.sasta_pos.customer.Customer;
import com.sastapos.sasta_pos.payment.Payment;
import com.sastapos.sasta_pos.payment.PaymentMethod;
import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.sale.SaleFilter;
import com.sastapos.sasta_pos.sale.SaleRepository;
import com.sastapos.sasta_pos.sale.SaleSpecifications;
import com.sastapos.sasta_pos.sale.SaleStatus;
import com.sastapos.sasta_pos.sale.SaleType;
import com.sastapos.sasta_pos.sale_item.SaleItem;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.util.NotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SalesReportService {

    private final SaleRepository saleRepository;

    public record SalesReportParams(
            LocalDate fromDate,
            LocalDate toDate,
            String format,
            UUID customerId,
            UUID userId,
            SaleType saleType,
            UUID productId,
            PaymentMethod paymentMethod,
            BigDecimal minTotalAmount,
            BigDecimal maxTotalAmount,
            String invoiceNumber
    ) {}

    @Transactional(readOnly = true)
    public SalesReportDTO buildReport(final User user, final SalesReportParams params) {
        validateParams(user, params);

        final Store store = user.getStore();
        final ZoneId zoneId = ZoneId.of(store.getTimezone() != null ? store.getTimezone() : "Asia/Karachi");

        final LocalDateTime fromDateTime = params.fromDate().atStartOfDay();
        final LocalDateTime toDateTime = params.toDate().atTime(LocalTime.MAX);

        // 1. Applied filters map
        final Map<String, String> appliedFilters = new LinkedHashMap<>();
        if (params.customerId() != null) {
            appliedFilters.put("Customer ID", params.customerId().toString());
        }
        if (params.userId() != null) {
            appliedFilters.put("Cashier ID", params.userId().toString());
        }
        if (params.saleType() != null) {
            appliedFilters.put("Sale Type", params.saleType().name());
        }
        if (params.productId() != null) {
            appliedFilters.put("Product ID", params.productId().toString());
        }
        if (params.paymentMethod() != null) {
            appliedFilters.put("Payment Method", params.paymentMethod().name());
        }
        if (params.minTotalAmount() != null || params.maxTotalAmount() != null) {
            appliedFilters.put("Amount Range",
                    (params.minTotalAmount() != null ? params.minTotalAmount().toPlainString() : "0.00")
                            + " - "
                            + (params.maxTotalAmount() != null ? params.maxTotalAmount().toPlainString() : "Unlimited"));
        }
        if (params.invoiceNumber() != null && !params.invoiceNumber().isBlank()) {
            appliedFilters.put("Invoice Number", params.invoiceNumber().trim());
        }

        // 2. Query completed sales
        final SaleFilter filter = new SaleFilter(
                fromDateTime,
                toDateTime,
                List.of(SaleStatus.COMPLETED),
                params.saleType() != null ? List.of(params.saleType()) : null,
                params.customerId(),
                params.userId(),
                params.invoiceNumber(),
                params.productId(),
                params.paymentMethod() != null ? List.of(params.paymentMethod()) : null,
                params.minTotalAmount(),
                params.maxTotalAmount(),
                null,
                null
        );

        final Specification<Sale> spec = SaleSpecifications.forStore(store.getId(), filter);
        final Sort sort = Sort.by(Sort.Direction.ASC, "soldAt").and(Sort.by(Sort.Direction.ASC, "id"));
        final List<Sale> sales = saleRepository.findAll(spec, sort);

        // 3. Transform sales and calculate totals
        long totalItemsCount = 0;
        BigDecimal totalTaxableAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalDiscount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalTax = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalSalesAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal cashCollected = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal bankCollected = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal creditAdded = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        final List<SalesReportDTO.SaleReportItemDTO> saleItemsDTOList = new ArrayList<>();
        int index = 1;

        for (final Sale sale : sales) {
            totalSalesAmount = totalSalesAmount.add(sale.getTotalAmount());
            totalDiscount = totalDiscount.add(sale.getDiscountAmount());
            if (sale.getRemaining() != null && sale.getRemaining().signum() > 0) {
                creditAdded = creditAdded.add(sale.getRemaining());
            }

            for (final Payment payment : sale.getPayments()) {
                if (!payment.isVoided()) {
                    if (payment.getMethod() == PaymentMethod.CASH) {
                        cashCollected = cashCollected.add(payment.getAmount());
                    } else if (payment.getMethod() == PaymentMethod.BANK) {
                        bankCollected = bankCollected.add(payment.getAmount());
                    }
                }
            }

            final List<SalesReportDTO.SaleLineItemDTO> lineItemsDTOList = new ArrayList<>();
            for (final SaleItem item : sale.getSaleItems()) {
                totalItemsCount++;
                totalTaxableAmount = totalTaxableAmount.add(item.getTaxableAmount());
                final BigDecimal taxAmt = item.getTotalTaxAmount() != null ? item.getTotalTaxAmount() : item.getSalesTaxAmount();
                totalTax = totalTax.add(taxAmt);

                lineItemsDTOList.add(new SalesReportDTO.SaleLineItemDTO(
                        item.getPctCode(),
                        item.getProductName(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        item.getDiscountAmount(),
                        item.getTaxRate() != null ? item.getTaxRate() : item.getSalesTaxRate(),
                        item.getTaxableAmount(),
                        taxAmt,
                        item.getLineTotal()
                ));
            }

            saleItemsDTOList.add(new SalesReportDTO.SaleReportItemDTO(
                    index++,
                    sale.getId(),
                    sale.getInvoiceNumber(),
                    sale.getSoldAt(),
                    sale.getCustomer() != null ? sale.getCustomer().getName() : null,
                    sale.getUser() != null ? sale.getUser().getName() : null,
                    sale.getSaleType(),
                    sale.getTotalAmount(),
                    sale.getTotalPaid(),
                    sale.getRemaining(),
                    lineItemsDTOList
            ));
        }

        // 4. Query Voided/Returned sales for Return / Refund strip
        final SaleFilter voidedFilter = new SaleFilter(
                fromDateTime,
                toDateTime,
                List.of(SaleStatus.VOIDED),
                params.saleType() != null ? List.of(params.saleType()) : null,
                params.customerId(),
                params.userId(),
                params.invoiceNumber(),
                params.productId(),
                params.paymentMethod() != null ? List.of(params.paymentMethod()) : null,
                params.minTotalAmount(),
                params.maxTotalAmount(),
                null,
                null
        );
        final List<Sale> voidedSales = saleRepository.findAll(SaleSpecifications.forStore(store.getId(), voidedFilter), sort);
        final List<SalesReportDTO.RefundReportItemDTO> refundsDTOList = new ArrayList<>();

        for (final Sale voided : voidedSales) {
            refundsDTOList.add(new SalesReportDTO.RefundReportItemDTO(
                    voided.getId(),
                    voided.getInvoiceNumber(),
                    voided.getVoidedAt() != null ? voided.getVoidedAt().toLocalDateTime() : voided.getSoldAt(),
                    voided.getCustomer() != null ? voided.getCustomer().getName() : null,
                    voided.getVoidReason() != null ? voided.getVoidReason() : "Sale Voided",
                    voided.getTotalAmount(),
                    "VOID_REVERSAL"
            ));
        }

        final SalesReportDTO.StoreHeaderDTO storeHeader = new SalesReportDTO.StoreHeaderDTO(
                store.getName(),
                store.getNtn(),
                store.getStrn(),
                store.getAddress(),
                store.getCurrencyCode(),
                store.getTimezone()
        );

        final SalesReportDTO.SalesReportSummaryDTO summary = new SalesReportDTO.SalesReportSummaryDTO(
                sales.size(),
                totalItemsCount,
                totalTaxableAmount,
                totalDiscount,
                totalTax,
                totalSalesAmount,
                cashCollected,
                bankCollected,
                creditAdded
        );

        return new SalesReportDTO(
                storeHeader,
                params.fromDate(),
                params.toDate(),
                OffsetDateTime.now(zoneId),
                appliedFilters,
                summary,
                saleItemsDTOList,
                refundsDTOList
        );
    }

    private void validateParams(final User user, final SalesReportParams params) {
        if (user.getStore() == null) {
            throw new NotFoundException("You do not have a store yet");
        }
        if (params.fromDate() == null || params.toDate() == null) {
            throw new BadRequestException("from_date and to_date are required");
        }
        if (params.fromDate().isAfter(params.toDate())) {
            throw new BadRequestException("from_date cannot be after to_date");
        }
        if (params.format() == null || (!params.format().equalsIgnoreCase("CSV")
                && !params.format().equalsIgnoreCase("PDF")
                && !params.format().equalsIgnoreCase("JSON"))) {
            throw new BadRequestException("format must be CSV, PDF, or JSON");
        }
        if (params.minTotalAmount() != null && params.maxTotalAmount() != null
                && params.minTotalAmount().compareTo(params.maxTotalAmount()) > 0) {
            throw new BadRequestException("minTotalAmount cannot be greater than maxTotalAmount");
        }
    }
}

