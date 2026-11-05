package com.sastapos.sasta_pos.customer.dto;

import com.sastapos.sasta_pos.ledger_entry.LedgerEntryType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record CustomerStatementDTO(
        StoreHeaderDTO store,
        CustomerHeaderDTO customer,
        OffsetDateTime fromDate,
        OffsetDateTime toDate,
        OffsetDateTime generatedAt,
        StatementSummaryDTO summary,
        List<StatementEntryDTO> entries
) {
    public record StoreHeaderDTO(
            String name,
            String ntn,
            String strn,
            String address,
            String currencyCode
    ) {}

    public record CustomerHeaderDTO(
            UUID id,
            String name,
            String phoneNumber,
            String ntn,
            String address,
            BigDecimal accountBalance
    ) {}

    public record StatementSummaryDTO(
            BigDecimal openingBalance,
            BigDecimal closingBalance,
            BigDecimal totalDebits,
            BigDecimal totalCredits,
            BigDecimal netChange,
            String balanceCallout
    ) {}

    public record StatementEntryDTO(
            UUID id,
            OffsetDateTime occurredAt,
            LedgerEntryType type,
            String referenceNumber,
            String description,
            BigDecimal debit,
            BigDecimal credit,
            BigDecimal runningBalance,
            Boolean voided
    ) {}
}

