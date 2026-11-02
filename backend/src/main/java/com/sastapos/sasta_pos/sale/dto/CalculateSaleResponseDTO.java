package com.sastapos.sasta_pos.sale.dto;

import com.sastapos.sasta_pos.sale.TaxPricingMode;
import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CalculateSaleResponseDTO {

    private TaxPricingMode taxPricingMode;
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private BigDecimal taxableAmount;
    private BigDecimal taxAmount;
    private BigDecimal furtherTaxAmount;
    private BigDecimal extraTaxAmount;
    private BigDecimal fedAmount;
    private BigDecimal salesTaxWithheldAmount;
    private BigDecimal incomeTaxWithheldAmount;
    private BigDecimal totalAmount;
    private BigDecimal netPayableAmount;
    private String customerRegistrationStatus;
    private Boolean furtherTaxApplies;
    private List<CalculateSaleLineResponseDTO> lines;

}

