package com.sastapos.sasta_pos.fbr;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

/**
 * Line item wire representation for FBR Digital Invoicing API v1.12.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FbrDiV112Item(
        Integer itemSNo,
        String hsCode,
        String productDescription,
        String rate,
        String uoM,
        BigDecimal quantity,
        BigDecimal valueSalesExcludingST,
        BigDecimal salesTaxApplicable,
        BigDecimal fixedNotifiedValueOrRetailPrice,
        BigDecimal salesTaxWithheldAtSource,
        BigDecimal extraTax,
        BigDecimal furtherTax,
        BigDecimal fedPayable,
        BigDecimal discount,
        String saleType,
        String sroScheduleNo,
        String sroItemSerialNo,
        BigDecimal totalValues
) {
}

