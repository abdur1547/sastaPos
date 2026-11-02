package com.sastapos.sasta_pos.tax_ledger.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AnnexureCReportDTO {

    private String taxPeriod;
    private String storeName;
    private String storeNtn;
    private String storeStrn;

    @Builder.Default
    private List<Row> rows = new ArrayList<>();

    private Summary summary;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private String buyerRegistrationStatus;
        private String buyerIdentifier;
        private String buyerStrn;
        private String buyerName;
        private String buyerType;
        private String buyerProvince;
        private String documentType;
        private String documentNumber;
        private String documentDate;
        private String pctCode;
        private String saleType;
        private BigDecimal taxRate;
        private BigDecimal taxableValue;
        private BigDecimal salesTax;
        private BigDecimal furtherTax;
        private BigDecimal extraTax;
        private BigDecimal salesTaxWithheld;
        private BigDecimal totalInvoiceValue;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Summary {
        private BigDecimal totalRegisteredTaxableValue;
        private BigDecimal totalRegisteredSalesTax;
        private BigDecimal totalUnregisteredTaxableValue;
        private BigDecimal totalUnregisteredSalesTax;
        private BigDecimal totalUnregisteredFurtherTax;
        private BigDecimal totalThirdScheduleTaxableValue;
        private BigDecimal totalThirdScheduleSalesTax;
        private BigDecimal totalExemptZeroRatedTaxableValue;
        private BigDecimal totalOutputSalesTaxPayable;
        private BigDecimal totalFurtherTaxPayable;
    }
}

