package com.sastapos.sasta_pos.tax_category.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TaxCategoryDTO {

    private UUID id;
    private String name;
    private String code;
    private Double rate;
    private String calculationType;
    private String taxType;
    private String scope;
    private Boolean isExempt;
    private Boolean isActive;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private UUID storeId;
    private OffsetDateTime dateCreated;
    private OffsetDateTime lastUpdated;

}

