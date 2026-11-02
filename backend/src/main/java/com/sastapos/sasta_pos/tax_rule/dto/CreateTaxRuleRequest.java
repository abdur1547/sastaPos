package com.sastapos.sasta_pos.tax_rule.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateTaxRuleRequest {

    @NotBlank(message = "Code cannot be blank")
    private String code;

    @NotBlank(message = "Name cannot be blank")
    private String name;

    @NotBlank(message = "Tax type cannot be blank")
    private String taxType;

    @NotNull(message = "Rate cannot be null")
    private BigDecimal rate;

    private String calculationBasis = "VALUE";

    private Boolean appliesToUnregisteredOnly = false;

    private Boolean appliesToWithholdingAgentsOnly = false;

    private String taxpayerCategory = "ALL";

    @NotNull(message = "Effective from date cannot be null")
    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    private String sroReference;

    private String jurisdiction = "FEDERAL_FBR";

    private Boolean isDefault = false;

}

