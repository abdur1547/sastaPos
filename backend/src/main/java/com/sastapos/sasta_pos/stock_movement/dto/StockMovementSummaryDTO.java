package com.sastapos.sasta_pos.stock_movement.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StockMovementSummaryDTO {
    private long movementCount;
    private Map<String, Long> countsPerType;
    private List<UnitQuantitySummaryDTO> quantitiesByUnit;
    private BigDecimal inventoryValueIn;
    private BigDecimal inventoryValueOut;
    private BigDecimal netInventoryValue;
    private long unknownCostMovementCount;
    private ProductHistorySummaryDTO productHistory;
    private List<Object> valuationCorrections;
}

