package com.sastapos.sasta_pos.stock_movement.dto;

import com.sastapos.sasta_pos.store.RowStatus;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StockMovementProductDTO {
    private UUID id;
    private String name;
    private String sku;
    private String barcode;
    private String pctCode;
    private RowStatus status;
    private UnitSummary unitOfMeasure;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UnitSummary {
        private UUID id;
        private String name;
        private String code;
        private Boolean allowsFraction;
    }
}

