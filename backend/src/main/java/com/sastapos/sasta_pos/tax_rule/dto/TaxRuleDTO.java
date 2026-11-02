package com.sastapos.sasta_pos.tax_rule.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TaxRuleDTO {

    private UUID id;
    private String code;
    private String name;
    private String taxType;
    private BigDecimal rate;
    private String calculationBasis;
    private Boolean appliesToUnregisteredOnly;
    private Boolean appliesToWithholdingAgentsOnly;
    private String taxpayerCategory;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private String sroReference;
    private String jurisdiction;
    private Boolean isDefault;
    private OffsetDateTime dateCreated;
    private OffsetDateTime lastUpdated;

}

