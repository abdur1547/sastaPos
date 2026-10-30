package com.sastapos.sasta_pos.stock_movement.dto;

import com.sastapos.sasta_pos.stock_movement.CostStatus;
import com.sastapos.sasta_pos.stock_movement.StockMovementReason;
import com.sastapos.sasta_pos.stock_movement.StockMovementType;
import com.sastapos.sasta_pos.store.RowStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record StockMovementFilter(
        OffsetDateTime from,
        OffsetDateTime to,
        UUID productId,
        UUID unitOfMeasureId,
        List<StockMovementType> type,
        String direction,
        StockMovementReason reason,
        UUID saleId,
        UUID purchaseId,
        UUID returnId,
        UUID customerId,
        UUID vendorId,
        UUID userId,
        Boolean isReversal,
        String source,
        RowStatus productStatus,
        CostStatus costStatus,
        BigDecimal minQuantity,
        BigDecimal maxQuantity,
        BigDecimal minQuantityBefore,
        BigDecimal maxQuantityBefore,
        BigDecimal minQuantityAfter,
        BigDecimal maxQuantityAfter,
        BigDecimal minUnitCost,
        BigDecimal maxUnitCost,
        BigDecimal minValueChange,
        BigDecimal maxValueChange,
        BigDecimal minInventoryValueAfter,
        BigDecimal maxInventoryValueAfter,
        String invoiceNumber,
        String supplierInvoiceNumber,
        String search
) {}

