package com.sastapos.sasta_pos.tax_ledger;

import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.tax_ledger.dto.TaxSummaryDTO;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.util.NotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
@Tag(name = "Statutory Reports & Registers")
public class ReportResource {

    private static final Pattern TAX_PERIOD_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final TaxLedgerService taxLedgerService;

    @GetMapping("/annexure-c")
    @Operation(summary = "Export FBR Annexure C Sales Tax Register as CSV or PDF (UC 7a)")
    public ResponseEntity<byte[]> getAnnexureC(
            @AuthenticationPrincipal final User user,
            @Parameter(description = "Statutory reporting tax period (YYYY-MM), e.g. 2026-10", required = true)
            @RequestParam("tax_period") final String taxPeriod,
            @Parameter(description = "Export format: CSV or PDF", example = "CSV")
            @RequestParam(value = "format", defaultValue = "CSV") final String format
    ) {
        final Store store = requireStore(user);
        final String period = validateTaxPeriod(taxPeriod);
        final String fmt = validateFormat(format);

        final byte[] content = taxLedgerService.exportAnnexureC(store, period, fmt);
        return buildFileResponse("annexure-c-" + period, fmt, content);
    }

    @GetMapping("/annexure-a")
    @Operation(summary = "Export FBR Annexure A Purchase Tax Register as CSV or PDF (UC 7b)")
    public ResponseEntity<byte[]> getAnnexureA(
            @AuthenticationPrincipal final User user,
            @Parameter(description = "Statutory reporting tax period (YYYY-MM), e.g. 2026-10", required = true)
            @RequestParam("tax_period") final String taxPeriod,
            @Parameter(description = "Export format: CSV or PDF", example = "CSV")
            @RequestParam(value = "format", defaultValue = "CSV") final String format
    ) {
        final Store store = requireStore(user);
        final String period = validateTaxPeriod(taxPeriod);
        final String fmt = validateFormat(format);

        final byte[] content = taxLedgerService.exportAnnexureA(store, period, fmt);
        return buildFileResponse("annexure-a-" + period, fmt, content);
    }

    @GetMapping(value = "/tax-summary", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get Monthly Sales Tax Return Summary & Reconciliation with Section 8B cap (UC 7c)")
    public ResponseEntity<TaxSummaryDTO> getTaxSummary(
            @AuthenticationPrincipal final User user,
            @Parameter(description = "Statutory reporting tax period (YYYY-MM), e.g. 2026-10", required = true)
            @RequestParam("tax_period") final String taxPeriod
    ) {
        final Store store = requireStore(user);
        final String period = validateTaxPeriod(taxPeriod);

        final TaxSummaryDTO summary = taxLedgerService.calculateTaxSummary(store, period);
        return ResponseEntity.ok(summary);
    }

    @GetMapping("/withholding-statement")
    @Operation(summary = "Export Withholding Tax Statement as CSV or PDF (UC 7d)")
    public ResponseEntity<byte[]> getWithholdingStatement(
            @AuthenticationPrincipal final User user,
            @Parameter(description = "Statutory reporting tax period (YYYY-MM), e.g. 2026-10", required = true)
            @RequestParam("tax_period") final String taxPeriod,
            @Parameter(description = "Withholding type: ALL, INCOME_TAX, or SALES_TAX", example = "ALL")
            @RequestParam(value = "type", defaultValue = "ALL") final String type,
            @Parameter(description = "Export format: CSV or PDF", example = "CSV")
            @RequestParam(value = "format", defaultValue = "CSV") final String format
    ) {
        final Store store = requireStore(user);
        final String period = validateTaxPeriod(taxPeriod);
        final String fmt = validateFormat(format);

        final byte[] content = taxLedgerService.exportWithholdingStatement(store, period, type, fmt);
        return buildFileResponse("withholding-statement-" + period, fmt, content);
    }

    private static Store requireStore(final User user) {
        if (user == null || user.getStore() == null) {
            throw new NotFoundException("You don't have a store yet");
        }
        return user.getStore();
    }

    private static String validateTaxPeriod(final String taxPeriod) {
        if (taxPeriod == null || !TAX_PERIOD_PATTERN.matcher(taxPeriod.trim()).matches()) {
            throw new BadRequestException("tax_period must be in YYYY-MM format (e.g. 2026-10)");
        }
        return taxPeriod.trim();
    }

    private static String validateFormat(final String format) {
        if (format == null) {
            throw new BadRequestException("format must be CSV or PDF");
        }
        final String upper = format.trim().toUpperCase(Locale.ROOT);
        if (!upper.equals("CSV") && !upper.equals("PDF")) {
            throw new BadRequestException("format must be CSV or PDF");
        }
        return upper;
    }

    private static ResponseEntity<byte[]> buildFileResponse(final String baseName, final String format, final byte[] content) {
        final String ext = format.equalsIgnoreCase("PDF") ? "pdf" : "csv";
        final MediaType mediaType = ext.equals("pdf")
                ? MediaType.APPLICATION_PDF
                : MediaType.parseMediaType("text/csv; charset=UTF-8");

        final String filename = baseName + "." + ext;
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(mediaType)
                .body(content);
    }
}

