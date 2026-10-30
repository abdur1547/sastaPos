package com.sastapos.sasta_pos.stock_movement.dto;

import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StockMovementSourceDTO {
    private String type; // "SALE", "PURCHASE", "RETURN", "MANUAL"
    private UUID id;
    private String invoiceNumber;
    private String supplierInvoiceNumber;
    private String partyName;
    private String partyType; // "CUSTOMER", "VENDOR"
}

