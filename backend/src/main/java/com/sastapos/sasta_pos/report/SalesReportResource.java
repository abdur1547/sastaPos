package com.sastapos.sasta_pos.report;

import com.sastapos.sasta_pos.payment.PaymentMethod;
import com.sastapos.sasta_pos.sale.SaleType;
import com.sastapos.sasta_pos.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController("salesReportResource")
@RequiredArgsConstructor
@RequestMapping("/api/reports")
@Tag(name = "Sales Reports", description = "Generate POS sales reports and registers")
@SecurityRequirement(name = "bearerAuth")
public class SalesReportResource {

    private final SalesReportService salesReportService;

    @GetMapping("/sales-report")
    @Operation(summary = "Generate sales report in CSV, PDF, or JSON format (UC 7)")
    @ApiResponse(responseCode = "200", description = "Report generated successfully")
    @ApiResponse(responseCode = "400", description = "Invalid parameters or date range")
    @ApiResponse(responseCode = "404", description = "User has no store yet")
    public ResponseEntity<?> getSalesReport(
            @AuthenticationPrincipal final User user,
            @Parameter(description = "Start of date range (inclusive), YYYY-MM-DD", required = true)
            @RequestParam(name = "from_date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate fromDate,
            @Parameter(description = "End of date range (inclusive), YYYY-MM-DD", required = true)
            @RequestParam(name = "to_date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate toDate,
            @Parameter(description = "Output format: CSV, PDF, or JSON", required = true)
            @RequestParam(defaultValue = "CSV") final String format,
            @RequestParam(required = false) final UUID customerId,
            @RequestParam(required = false) final UUID userId,
            @RequestParam(required = false) final SaleType saleType,
            @RequestParam(required = false) final UUID productId,
            @RequestParam(required = false) final PaymentMethod paymentMethod,
            @RequestParam(required = false) final BigDecimal minTotalAmount,
            @RequestParam(required = false) final BigDecimal maxTotalAmount,
            @RequestParam(required = false) final String invoiceNumber) {

        final SalesReportService.SalesReportParams params = new SalesReportService.SalesReportParams(
                fromDate, toDate, format, customerId, userId, saleType, productId,
                paymentMethod, minTotalAmount, maxTotalAmount, invoiceNumber
        );

        final SalesReportDTO report = salesReportService.buildReport(user, params);

        if ("JSON".equalsIgnoreCase(format)) {
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(report);
        }

        final String filename = "sales-report-" + fromDate + "_to_" + toDate;

        if ("PDF".equalsIgnoreCase(format)) {
            final byte[] pdfBytes = SalesReportPdfGenerator.generate(report);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + ".pdf\"")
                    .body(pdfBytes);
        }

        // CSV default
        final byte[] csvBytes = SalesReportCsvGenerator.generate(report);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + ".csv\"")
                .body(csvBytes);
    }
}

