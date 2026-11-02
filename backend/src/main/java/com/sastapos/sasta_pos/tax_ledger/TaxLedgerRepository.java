package com.sastapos.sasta_pos.tax_ledger;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface TaxLedgerRepository extends JpaRepository<TaxLedger, UUID> {

    List<TaxLedger> findByStoreIdAndTaxPeriodAndDirectionOrderByOccurredAtAsc(
            UUID storeId, String taxPeriod, TaxLedgerDirection direction);

    List<TaxLedger> findByStoreIdAndTaxPeriodOrderByOccurredAtAsc(
            UUID storeId, String taxPeriod);

    List<TaxLedger> findByStoreIdAndDocumentId(UUID storeId, UUID documentId);

    List<TaxLedger> findByDocumentIdAndDirectionAndTransactionType(
            UUID documentId, TaxLedgerDirection direction, TaxLedgerTransactionType transactionType);

    @Transactional
    @Modifying
    @Query("UPDATE TaxLedger t SET t.reversalOfTaxEntryId = NULL")
    void clearReversalReferences();
}
