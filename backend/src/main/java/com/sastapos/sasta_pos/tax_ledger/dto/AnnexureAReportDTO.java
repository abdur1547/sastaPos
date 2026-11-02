package com.sastapos.sasta_pos.tax_ledger.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AnnexureAReportDTO {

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
        private String supplierRegistrationStatus;
        private String supplierNtn;
        private String supplierStrn;
        private String supplierName;
        private String supplierInvoiceNumber;
        private String invoiceDate;
        private String pctCode;
        private BigDecimal taxRate;
        private BigDecimal purchaseValue;
        private BigDecimal salesTaxPaid;
        private String admissibilityStatus;
        private String inadmissibleReason;
        private BigDecimal recoverableInputTax;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Summary {
        private BigDecimal totalPurchaseValue;
        private BigDecimal totalInputTaxPaid;
        private BigDecimal totalAdmissibleInputTax;
        private BigDecimal totalInadmissibleInputTax;

        @Builder.Default
        private Map<String, BigDecimal> inadmissibleByReason = new LinkedHashMap<>();
    }
}

