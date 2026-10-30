package com.sastapos.sasta_pos.stock_movement.dto;

import java.math.BigDecimal;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ProductHistorySummaryDTO {
    private UUID productId;
    private String productName;
    private BigDecimal currentStockQuantity;
    private BigDecimal currentInventoryValue;
    private BigDecimal currentAverageCost;
    private BigDecimal openingQuantity;
    private BigDecimal closingQuantity;
    private BigDecimal openingValue;
    private BigDecimal closingValue;
}

