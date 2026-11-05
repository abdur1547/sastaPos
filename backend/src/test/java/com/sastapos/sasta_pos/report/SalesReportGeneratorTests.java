package com.sastapos.sasta_pos.report;

import com.sastapos.sasta_pos.customer.CustomerStatementCsvGenerator;
import com.sastapos.sasta_pos.customer.CustomerStatementPdfGenerator;
import com.sastapos.sasta_pos.customer.dto.CustomerStatementDTO;
import com.sastapos.sasta_pos.ledger_entry.LedgerEntryType;
import com.sastapos.sasta_pos.sale.SaleType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SalesReportGeneratorTests {

    @Test
    @DisplayName("SalesReportCsvGenerator generates valid CSV content")
    void testSalesReportCsvGenerator() {
        final SalesReportDTO.StoreHeaderDTO store = new SalesReportDTO.StoreHeaderDTO(
                "Test Store", "1234567-8", "987654321", "Lahore, Pakistan", "PKR", "Asia/Karachi"
        );
        final SalesReportDTO.SalesReportSummaryDTO summary = new SalesReportDTO.SalesReportSummaryDTO(
                1, 2, new BigDecimal("1000.00"), new BigDecimal("50.00"), new BigDecimal("180.00"),
                new BigDecimal("1130.00"), new BigDecimal("1000.00"), BigDecimal.ZERO, new BigDecimal("130.00")
        );
        final SalesReportDTO.SaleLineItemDTO lineItem = new SalesReportDTO.SaleLineItemDTO(
                "0902.4010", "Black Tea 500g", new BigDecimal("2.00"), new BigDecimal("500.00"),
                new BigDecimal("50.00"), new BigDecimal("18.00"), new BigDecimal("950.00"),
                new BigDecimal("171.00"), new BigDecimal("1121.00")
        );
        final SalesReportDTO.SaleReportItemDTO sale = new SalesReportDTO.SaleReportItemDTO(
                1, UUID.randomUUID(), "INV-001", LocalDateTime.of(2026, 11, 1, 10, 30),
                "Walk-in Customer", "Cashier 1", SaleType.DEBIT, new BigDecimal("1121.00"),
                new BigDecimal("1121.00"), BigDecimal.ZERO, List.of(lineItem)
        );

        final SalesReportDTO report = new SalesReportDTO(
                store, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 5),
                OffsetDateTime.now(), Map.of("Cashier", "Cashier 1"), summary,
                List.of(sale), List.of()
        );

        final byte[] csvBytes = SalesReportCsvGenerator.generate(report);
        assertThat(csvBytes).isNotEmpty();

        final String csv = new String(csvBytes);
        assertThat(csv).contains("Test Store");
        assertThat(csv).contains("INV-001");
        assertThat(csv).contains("Black Tea 500g");
        assertThat(csv).contains("0902.4010");
        assertThat(csv).contains("1121.00");
    }

    @Test
    @DisplayName("SalesReportPdfGenerator generates valid PDF bytes")
    void testSalesReportPdfGenerator() {
        final SalesReportDTO.StoreHeaderDTO store = new SalesReportDTO.StoreHeaderDTO(
                "Test Store", "1234567-8", "987654321", "Lahore, Pakistan", "PKR", "Asia/Karachi"
        );
        final SalesReportDTO.SalesReportSummaryDTO summary = new SalesReportDTO.SalesReportSummaryDTO(
                1, 1, new BigDecimal("1000.00"), BigDecimal.ZERO, new BigDecimal("180.00"),
                new BigDecimal("1180.00"), new BigDecimal("1180.00"), BigDecimal.ZERO, BigDecimal.ZERO
        );
        final SalesReportDTO report = new SalesReportDTO(
                store, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 5),
                OffsetDateTime.now(), Map.of(), summary, List.of(), List.of()
        );

        final byte[] pdfBytes = SalesReportPdfGenerator.generate(report);
        assertThat(pdfBytes).isNotEmpty();
        // PDF magic header %PDF-
        assertThat(new String(pdfBytes, 0, 5)).isEqualTo("%PDF-");
    }

    @Test
    @DisplayName("CustomerStatementCsvGenerator generates valid statement CSV")
    void testCustomerStatementCsvGenerator() {
        final CustomerStatementDTO.StoreHeaderDTO store = new CustomerStatementDTO.StoreHeaderDTO(
                "Test Store", "1234567-8", null, "Lahore", "PKR"
        );
        final CustomerStatementDTO.CustomerHeaderDTO customer = new CustomerStatementDTO.CustomerHeaderDTO(
                UUID.randomUUID(), "Ali Traders", "03001234567", "9876543-1", "Lahore", new BigDecimal("5000.00")
        );
        final CustomerStatementDTO.StatementSummaryDTO summary = new CustomerStatementDTO.StatementSummaryDTO(
                new BigDecimal("2000.00"), new BigDecimal("5000.00"), new BigDecimal("4000.00"),
                new BigDecimal("1000.00"), new BigDecimal("3000.00"), "Customer owes you Rs 5000.00"
        );
        final CustomerStatementDTO.StatementEntryDTO entry = new CustomerStatementDTO.StatementEntryDTO(
                UUID.randomUUID(), OffsetDateTime.now(), LedgerEntryType.SALE, "INV-100",
                "Sale INV-100", new BigDecimal("4000.00"), null, new BigDecimal("6000.00"), false
        );

        final CustomerStatementDTO statement = new CustomerStatementDTO(
                store, customer, OffsetDateTime.now().minusDays(5), OffsetDateTime.now(),
                OffsetDateTime.now(), summary, List.of(entry)
        );

        final byte[] csvBytes = CustomerStatementCsvGenerator.generate(statement);
        assertThat(csvBytes).isNotEmpty();
        final String csv = new String(csvBytes);
        assertThat(csv).contains("Ali Traders");
        assertThat(csv).contains("INV-100");
        assertThat(csv).contains("Customer owes you Rs 5000.00");
    }

    @Test
    @DisplayName("CustomerStatementPdfGenerator generates valid statement PDF")
    void testCustomerStatementPdfGenerator() {
        final CustomerStatementDTO.StoreHeaderDTO store = new CustomerStatementDTO.StoreHeaderDTO(
                "Test Store", "1234567-8", null, "Lahore", "PKR"
        );
        final CustomerStatementDTO.CustomerHeaderDTO customer = new CustomerStatementDTO.CustomerHeaderDTO(
                UUID.randomUUID(), "Ali Traders", "03001234567", "9876543-1", "Lahore", new BigDecimal("0.00")
        );
        final CustomerStatementDTO.StatementSummaryDTO summary = new CustomerStatementDTO.StatementSummaryDTO(
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("1000.00"),
                new BigDecimal("1000.00"), BigDecimal.ZERO, "Settled"
        );

        final CustomerStatementDTO statement = new CustomerStatementDTO(
                store, customer, null, null,
                OffsetDateTime.now(), summary, List.of()
        );

        final byte[] pdfBytes = CustomerStatementPdfGenerator.generate(statement);
        assertThat(pdfBytes).isNotEmpty();
        assertThat(new String(pdfBytes, 0, 5)).isEqualTo("%PDF-");
    }
}

