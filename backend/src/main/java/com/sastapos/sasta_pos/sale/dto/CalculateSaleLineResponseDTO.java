package com.sastapos.sasta_pos.sale.dto;

import com.sastapos.sasta_pos.product.TaxBasis;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CalculateSaleLineResponseDTO {

    private UUID productId;
    private String productName;
    private String pctCode;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal discountAmount;
    private BigDecimal taxableAmount;
    private TaxBasis taxBasis;
    private BigDecimal retailPrice;
    private BigDecimal taxBase;
    private BigDecimal salesTaxRate;
    private BigDecimal salesTaxAmount;
    private BigDecimal furtherTaxRate;
    private BigDecimal furtherTaxAmount;
    private BigDecimal extraTaxRate;
    private BigDecimal extraTaxAmount;
    private BigDecimal fedRate;
    private BigDecimal fedAmount;
    private BigDecimal salesTaxWithheldRate;
    private BigDecimal salesTaxWithheldAmount;
    private BigDecimal incomeTaxWithheldRate;
    private BigDecimal incomeTaxWithheldAmount;
    private BigDecimal totalTaxAmount;
    private BigDecimal lineTotal;

}

