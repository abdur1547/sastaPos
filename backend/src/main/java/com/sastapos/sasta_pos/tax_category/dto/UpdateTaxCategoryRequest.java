package com.sastapos.sasta_pos.tax_category.dto;

import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateTaxCategoryRequest {

    private String name;

    private Double rate;

    private String calculationType;

    private String taxType;

    private String scope;

    private Boolean isExempt;

    private Boolean isActive;

    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

}

