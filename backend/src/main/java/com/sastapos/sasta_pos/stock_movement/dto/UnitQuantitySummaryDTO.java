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
public class UnitQuantitySummaryDTO {
    private UUID unitId;
    private String unitName;
    private String unitCode;
    private BigDecimal quantityIn;
    private BigDecimal quantityOut;
    private BigDecimal netQuantity;
}

