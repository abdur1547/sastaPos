package com.sastapos.sasta_pos.stock_movement;

import com.sastapos.sasta_pos.stock_movement.dto.StockMovementFilter;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementPageResponse;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementSummaryDTO;
import com.sastapos.sasta_pos.store.RowStatus;
import com.sastapos.sasta_pos.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StockMovementResource {

    private final StockMovementQueryService stockMovementQueryService;

    @GetMapping("/api/stock-movements")
    @Operation(summary = "List all product-level stock movements of the user's store (filters, pagination, sorting)")
    @ApiResponse(responseCode = "200", description = "Page of stock movements")
    public ResponseEntity<StockMovementPageResponse> listStockMovements(
            @AuthenticationPrincipal final User user,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime to,
            @RequestParam(name = "productId", required = false) final UUID productId,
            @RequestParam(name = "unitOfMeasureId", required = false) final UUID unitOfMeasureId,
            @RequestParam(name = "type", required = false) final List<StockMovementType> type,
            @RequestParam(name = "direction", required = false) final String direction,
            @RequestParam(name = "reason", required = false) final StockMovementReason reason,
            @RequestParam(name = "saleId", required = false) final UUID saleId,
            @RequestParam(name = "purchaseId", required = false) final UUID purchaseId,
            @RequestParam(name = "returnId", required = false) final UUID returnId,
            @RequestParam(name = "customerId", required = false) final UUID customerId,
            @RequestParam(name = "vendorId", required = false) final UUID vendorId,
            @RequestParam(name = "userId", required = false) final UUID userId,
            @RequestParam(name = "isReversal", required = false) final Boolean isReversal,
            @RequestParam(name = "source", required = false) final String source,
            @RequestParam(name = "productStatus", required = false) final RowStatus productStatus,
            @RequestParam(name = "costStatus", required = false) final CostStatus costStatus,
            @RequestParam(name = "minQuantity", required = false) final BigDecimal minQuantity,
            @RequestParam(name = "maxQuantity", required = false) final BigDecimal maxQuantity,
            @RequestParam(name = "minQuantityBefore", required = false) final BigDecimal minQuantityBefore,
            @RequestParam(name = "maxQuantityBefore", required = false) final BigDecimal maxQuantityBefore,
            @RequestParam(name = "minQuantityAfter", required = false) final BigDecimal minQuantityAfter,
            @RequestParam(name = "maxQuantityAfter", required = false) final BigDecimal maxQuantityAfter,
            @RequestParam(name = "minUnitCost", required = false) final BigDecimal minUnitCost,
            @RequestParam(name = "maxUnitCost", required = false) final BigDecimal maxUnitCost,
            @RequestParam(name = "minValueChange", required = false) final BigDecimal minValueChange,
            @RequestParam(name = "maxValueChange", required = false) final BigDecimal maxValueChange,
            @RequestParam(name = "minInventoryValueAfter", required = false) final BigDecimal minInventoryValueAfter,
            @RequestParam(name = "maxInventoryValueAfter", required = false) final BigDecimal maxInventoryValueAfter,
            @RequestParam(name = "invoiceNumber", required = false) final String invoiceNumber,
            @RequestParam(name = "supplierInvoiceNumber", required = false) final String supplierInvoiceNumber,
            @RequestParam(name = "search", required = false) final String search,
            @RequestParam(name = "page", defaultValue = "0") final int page,
            @RequestParam(name = "size", defaultValue = "20") final int size,
            @RequestParam(name = "sortBy", defaultValue = "occurredAt") final String sortBy,
            @RequestParam(name = "sortDir", defaultValue = "desc") final String sortDir
    ) {
        final StockMovementFilter filter = new StockMovementFilter(
                from, to, productId, unitOfMeasureId, type, direction, reason, saleId, purchaseId, returnId,
                customerId, vendorId, userId, isReversal, source, productStatus, costStatus, minQuantity, maxQuantity,
                minQuantityBefore, maxQuantityBefore, minQuantityAfter, maxQuantityAfter, minUnitCost, maxUnitCost,
                minValueChange, maxValueChange, minInventoryValueAfter, maxInventoryValueAfter, invoiceNumber,
                supplierInvoiceNumber, search
        );
        return ResponseEntity.ok(stockMovementQueryService.findAll(user, filter, page, size, sortBy, sortDir));
    }

    @GetMapping("/api/stock-movements/summary")
    @Operation(summary = "Summary totals for stock movements matching the given filters")
    @ApiResponse(responseCode = "200", description = "Stock movement register summary")
    public ResponseEntity<StockMovementSummaryDTO> summarizeStockMovements(
            @AuthenticationPrincipal final User user,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime to,
            @RequestParam(name = "productId", required = false) final UUID productId,
            @RequestParam(name = "unitOfMeasureId", required = false) final UUID unitOfMeasureId,
            @RequestParam(name = "type", required = false) final List<StockMovementType> type,
            @RequestParam(name = "direction", required = false) final String direction,
            @RequestParam(name = "reason", required = false) final StockMovementReason reason,
            @RequestParam(name = "saleId", required = false) final UUID saleId,
            @RequestParam(name = "purchaseId", required = false) final UUID purchaseId,
            @RequestParam(name = "returnId", required = false) final UUID returnId,
            @RequestParam(name = "customerId", required = false) final UUID customerId,
            @RequestParam(name = "vendorId", required = false) final UUID vendorId,
            @RequestParam(name = "userId", required = false) final UUID userId,
            @RequestParam(name = "isReversal", required = false) final Boolean isReversal,
            @RequestParam(name = "source", required = false) final String source,
            @RequestParam(name = "productStatus", required = false) final RowStatus productStatus,
            @RequestParam(name = "costStatus", required = false) final CostStatus costStatus,
            @RequestParam(name = "minQuantity", required = false) final BigDecimal minQuantity,
            @RequestParam(name = "maxQuantity", required = false) final BigDecimal maxQuantity,
            @RequestParam(name = "minQuantityBefore", required = false) final BigDecimal minQuantityBefore,
            @RequestParam(name = "maxQuantityBefore", required = false) final BigDecimal maxQuantityBefore,
            @RequestParam(name = "minQuantityAfter", required = false) final BigDecimal minQuantityAfter,
            @RequestParam(name = "maxQuantityAfter", required = false) final BigDecimal maxQuantityAfter,
            @RequestParam(name = "minUnitCost", required = false) final BigDecimal minUnitCost,
            @RequestParam(name = "maxUnitCost", required = false) final BigDecimal maxUnitCost,
            @RequestParam(name = "minValueChange", required = false) final BigDecimal minValueChange,
            @RequestParam(name = "maxValueChange", required = false) final BigDecimal maxValueChange,
            @RequestParam(name = "minInventoryValueAfter", required = false) final BigDecimal minInventoryValueAfter,
            @RequestParam(name = "maxInventoryValueAfter", required = false) final BigDecimal maxInventoryValueAfter,
            @RequestParam(name = "invoiceNumber", required = false) final String invoiceNumber,
            @RequestParam(name = "supplierInvoiceNumber", required = false) final String supplierInvoiceNumber,
            @RequestParam(name = "search", required = false) final String search
    ) {
        final StockMovementFilter filter = new StockMovementFilter(
                from, to, productId, unitOfMeasureId, type, direction, reason, saleId, purchaseId, returnId,
                customerId, vendorId, userId, isReversal, source, productStatus, costStatus, minQuantity, maxQuantity,
                minQuantityBefore, maxQuantityBefore, minQuantityAfter, maxQuantityAfter, minUnitCost, maxUnitCost,
                minValueChange, maxValueChange, minInventoryValueAfter, maxInventoryValueAfter, invoiceNumber,
                supplierInvoiceNumber, search
        );
        return ResponseEntity.ok(stockMovementQueryService.summarize(user, filter));
    }

    @GetMapping("/api/products/{id}/stock-movements")
    @Operation(summary = "Product stock movement history (productId fixed to route)")
    @ApiResponse(responseCode = "200", description = "Page of stock movements for product")
    public ResponseEntity<StockMovementPageResponse> getProductStockMovements(
            @AuthenticationPrincipal final User user,
            @PathVariable(name = "id") final UUID productId,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime to,
            @RequestParam(name = "productId", required = false) final UUID queryProductId,
            @RequestParam(name = "unitOfMeasureId", required = false) final UUID unitOfMeasureId,
            @RequestParam(name = "type", required = false) final List<StockMovementType> type,
            @RequestParam(name = "direction", required = false) final String direction,
            @RequestParam(name = "reason", required = false) final StockMovementReason reason,
            @RequestParam(name = "saleId", required = false) final UUID saleId,
            @RequestParam(name = "purchaseId", required = false) final UUID purchaseId,
            @RequestParam(name = "returnId", required = false) final UUID returnId,
            @RequestParam(name = "customerId", required = false) final UUID customerId,
            @RequestParam(name = "vendorId", required = false) final UUID vendorId,
            @RequestParam(name = "userId", required = false) final UUID userId,
            @RequestParam(name = "isReversal", required = false) final Boolean isReversal,
            @RequestParam(name = "source", required = false) final String source,
            @RequestParam(name = "productStatus", required = false) final RowStatus productStatus,
            @RequestParam(name = "costStatus", required = false) final CostStatus costStatus,
            @RequestParam(name = "minQuantity", required = false) final BigDecimal minQuantity,
            @RequestParam(name = "maxQuantity", required = false) final BigDecimal maxQuantity,
            @RequestParam(name = "minQuantityBefore", required = false) final BigDecimal minQuantityBefore,
            @RequestParam(name = "maxQuantityBefore", required = false) final BigDecimal maxQuantityBefore,
            @RequestParam(name = "minQuantityAfter", required = false) final BigDecimal minQuantityAfter,
            @RequestParam(name = "maxQuantityAfter", required = false) final BigDecimal maxQuantityAfter,
            @RequestParam(name = "minUnitCost", required = false) final BigDecimal minUnitCost,
            @RequestParam(name = "maxUnitCost", required = false) final BigDecimal maxUnitCost,
            @RequestParam(name = "minValueChange", required = false) final BigDecimal minValueChange,
            @RequestParam(name = "maxValueChange", required = false) final BigDecimal maxValueChange,
            @RequestParam(name = "minInventoryValueAfter", required = false) final BigDecimal minInventoryValueAfter,
            @RequestParam(name = "maxInventoryValueAfter", required = false) final BigDecimal maxInventoryValueAfter,
            @RequestParam(name = "invoiceNumber", required = false) final String invoiceNumber,
            @RequestParam(name = "supplierInvoiceNumber", required = false) final String supplierInvoiceNumber,
            @RequestParam(name = "search", required = false) final String search,
            @RequestParam(name = "page", defaultValue = "0") final int page,
            @RequestParam(name = "size", defaultValue = "20") final int size,
            @RequestParam(name = "sortBy", defaultValue = "occurredAt") final String sortBy,
            @RequestParam(name = "sortDir", defaultValue = "desc") final String sortDir
    ) {
        final StockMovementFilter filter = new StockMovementFilter(
                from, to, queryProductId, unitOfMeasureId, type, direction, reason, saleId, purchaseId, returnId,
                customerId, vendorId, userId, isReversal, source, productStatus, costStatus, minQuantity, maxQuantity,
                minQuantityBefore, maxQuantityBefore, minQuantityAfter, maxQuantityAfter, minUnitCost, maxUnitCost,
                minValueChange, maxValueChange, minInventoryValueAfter, maxInventoryValueAfter, invoiceNumber,
                supplierInvoiceNumber, search
        );
        return ResponseEntity.ok(stockMovementQueryService.getProductStockMovements(user, productId, filter, page, size, sortBy, sortDir));
    }

    @GetMapping({"/api/reports/inventory-report", "/api/stock-movements/inventory-report"})
    @Operation(summary = "Export inventory movement report as CSV or PDF")
    public ResponseEntity<byte[]> exportInventoryReport(
            @AuthenticationPrincipal final User user,
            @RequestParam(name = "from_date") final String fromDate,
            @RequestParam(name = "to_date") final String toDate,
            @RequestParam(name = "format") final String format,
            @RequestParam(name = "productId", required = false) final UUID productId,
            @RequestParam(name = "unitOfMeasureId", required = false) final UUID unitOfMeasureId,
            @RequestParam(name = "type", required = false) final List<StockMovementType> type,
            @RequestParam(name = "direction", required = false) final String direction,
            @RequestParam(name = "reason", required = false) final StockMovementReason reason,
            @RequestParam(name = "saleId", required = false) final UUID saleId,
            @RequestParam(name = "purchaseId", required = false) final UUID purchaseId,
            @RequestParam(name = "returnId", required = false) final UUID returnId,
            @RequestParam(name = "customerId", required = false) final UUID customerId,
            @RequestParam(name = "vendorId", required = false) final UUID vendorId,
            @RequestParam(name = "userId", required = false) final UUID userId,
            @RequestParam(name = "isReversal", required = false) final Boolean isReversal,
            @RequestParam(name = "source", required = false) final String source,
            @RequestParam(name = "productStatus", required = false) final RowStatus productStatus,
            @RequestParam(name = "costStatus", required = false) final CostStatus costStatus,
            @RequestParam(name = "minQuantity", required = false) final BigDecimal minQuantity,
            @RequestParam(name = "maxQuantity", required = false) final BigDecimal maxQuantity,
            @RequestParam(name = "minQuantityBefore", required = false) final BigDecimal minQuantityBefore,
            @RequestParam(name = "maxQuantityBefore", required = false) final BigDecimal maxQuantityBefore,
            @RequestParam(name = "minQuantityAfter", required = false) final BigDecimal minQuantityAfter,
            @RequestParam(name = "maxQuantityAfter", required = false) final BigDecimal maxQuantityAfter,
            @RequestParam(name = "minUnitCost", required = false) final BigDecimal minUnitCost,
            @RequestParam(name = "maxUnitCost", required = false) final BigDecimal maxUnitCost,
            @RequestParam(name = "minValueChange", required = false) final BigDecimal minValueChange,
            @RequestParam(name = "maxValueChange", required = false) final BigDecimal maxValueChange,
            @RequestParam(name = "minInventoryValueAfter", required = false) final BigDecimal minInventoryValueAfter,
            @RequestParam(name = "maxInventoryValueAfter", required = false) final BigDecimal maxInventoryValueAfter,
            @RequestParam(name = "invoiceNumber", required = false) final String invoiceNumber,
            @RequestParam(name = "supplierInvoiceNumber", required = false) final String supplierInvoiceNumber,
            @RequestParam(name = "search", required = false) final String search
    ) {
        final StockMovementFilter filter = new StockMovementFilter(
                null, null, productId, unitOfMeasureId, type, direction, reason, saleId, purchaseId, returnId,
                customerId, vendorId, userId, isReversal, source, productStatus, costStatus, minQuantity, maxQuantity,
                minQuantityBefore, maxQuantityBefore, minQuantityAfter, maxQuantityAfter, minUnitCost, maxUnitCost,
                minValueChange, maxValueChange, minInventoryValueAfter, maxInventoryValueAfter, invoiceNumber,
                supplierInvoiceNumber, search
        );

        final byte[] reportBytes = stockMovementQueryService.exportReport(user, fromDate, toDate, format, filter);

        final String ext = format != null && format.equalsIgnoreCase("PDF") ? "pdf" : "csv";
        final MediaType mediaType = ext.equals("pdf") ? MediaType.APPLICATION_PDF : MediaType.parseMediaType("text/csv");
        final String filename = "inventory-report-" + fromDate + "_to_" + toDate + "." + ext;

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(mediaType)
                .body(reportBytes);
    }
}

