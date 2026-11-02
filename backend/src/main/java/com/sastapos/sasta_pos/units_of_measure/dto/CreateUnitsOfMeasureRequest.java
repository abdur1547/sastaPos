package com.sastapos.sasta_pos.units_of_measure.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateUnitsOfMeasureRequest {

    @NotBlank(message = "Name cannot be blank")
    private String name;

    @NotBlank(message = "Code cannot be blank")
    private String code;

    private Boolean allowsFraction = true;

    private Boolean isActive = true;

    private Boolean isFbrStandard = false;

    private String fbrUomCode;

    private String fbrUomDescription;

    private UUID baseUnitId;

    @Positive(message = "Conversion factor must be greater than zero")
    private BigDecimal conversionFactor = BigDecimal.ONE;

}

