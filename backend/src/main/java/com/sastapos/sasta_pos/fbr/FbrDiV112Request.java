package com.sastapos.sasta_pos.fbr;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Invoice wire format for FBR Digital Invoicing API v1.12 POST submit / validate.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FbrDiV112Request(
        String invoiceType,
        String invoiceDate,
        String sellerNTNCNIC,
        String sellerBusinessName,
        String sellerProvince,
        String sellerAddress,
        String buyerNTNCNIC,
        String buyerBusinessName,
        String buyerProvince,
        String buyerAddress,
        String buyerRegistrationType,
        String invoiceRefNo,
        String scenarioId,
        List<FbrDiV112Item> items
) {
}

