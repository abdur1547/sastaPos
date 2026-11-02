package com.sastapos.sasta_pos.units_of_measure.dto;

import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateUnitsOfMeasureRequest {

    private String name;

    private Boolean allowsFraction;

    private Boolean isActive;

    private String fbrUomCode;

    private String fbrUomDescription;

    private UUID baseUnitId;

    @Positive(message = "Conversion factor must be greater than zero")
    private BigDecimal conversionFactor;

}

