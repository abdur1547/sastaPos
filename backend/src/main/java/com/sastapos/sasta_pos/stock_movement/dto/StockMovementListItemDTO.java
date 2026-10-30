package com.sastapos.sasta_pos.stock_movement.dto;

import com.sastapos.sasta_pos.stock_movement.CostStatus;
import com.sastapos.sasta_pos.stock_movement.StockMovementReason;
import com.sastapos.sasta_pos.stock_movement.StockMovementType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class StockMovementListItemDTO {

    private UUID id;
    private OffsetDateTime occurredAt;
    private StockMovementType type;
    private String direction; // "IN" or "OUT"
    private String movementLabel; // "Sale", "Sale void reversal", "Sale return", "Purchase", "Purchase void reversal", "Purchase return", "Adjustment in", "Adjustment out"
    private BigDecimal quantity;
    private BigDecimal quantityIn;
    private BigDecimal quantityOut;
    private BigDecimal quantityBefore;
    private BigDecimal quantityAfter;
    private BigDecimal unitCost;
    private BigDecimal valueChange;
    private BigDecimal inventoryValueBefore;
    private BigDecimal inventoryValueAfter;
    private BigDecimal averageCostBefore;
    private BigDecimal averageCostAfter;
    private CostStatus costStatus;
    private String description;
    private StockMovementReason reason;
    private UUID reversalOfMovementId;
    private Boolean isReversal;
    private StockMovementProductDTO product;
    private StockMovementSourceDTO source;
    private StockMovementActorDTO actor;
    private String syncStatus; // "SYNCED"

}

