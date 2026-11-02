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
public class WithholdingStatementReportDTO {

    private String taxPeriod;
    private String statementType;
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
        private int serialNumber;
        private String withholdingType;
        private String documentNumber;
        private String documentDate;
        private String partyType;
        private String partyName;
        private String partyNtnCnic;
        private String partyStrn;
        private String partyRegistrationStatus;
        private BigDecimal taxableBase;
        private BigDecimal taxRate;
        private BigDecimal taxAmount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Summary {
        private int totalEntries;
        private BigDecimal totalTaxableBase;
        private BigDecimal totalSalesTaxWithheld;
        private BigDecimal totalIncomeTaxWithheld;
        private BigDecimal grandTotalWithheld;
    }
}

