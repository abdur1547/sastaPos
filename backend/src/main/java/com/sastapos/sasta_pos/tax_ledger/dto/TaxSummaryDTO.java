package com.sastapos.sasta_pos.tax_ledger.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaxSummaryDTO {

    private String taxPeriod;
    private String storeStrn;
    private String taxpayerCategory;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private BigDecimal totalOutputTax;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private BigDecimal totalEligibleInputTax;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private BigDecimal section8bCapPercentage;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private BigDecimal maxAllowableInputTax;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private BigDecimal inputTaxCarriedForward;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private BigDecimal netSalesTaxPayable;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private BigDecimal furtherTaxPayable;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private BigDecimal salesTaxWithheldByBuyers;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private BigDecimal netPayableToFBR;
}

