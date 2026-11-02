package com.sastapos.sasta_pos.tax_category.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateTaxCategoryRequest {

    @NotBlank(message = "Name cannot be blank")
    private String name;

    @NotBlank(message = "Code cannot be blank")
    private String code;

    @NotNull(message = "Rate cannot be null")
    private Double rate;

    private String calculationType = "PERCENTAGE";

    private String taxType = "SALES_TAX";

    private String scope = "FEDERAL_FBR";

    private Boolean isExempt = false;

    private Boolean isActive = true;

    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

}

