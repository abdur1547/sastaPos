package com.sastapos.sasta_pos.fbr;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface FbrDocumentRepository extends JpaRepository<FbrDocument, UUID> {

    Optional<FbrDocument> findByIdAndStoreId(UUID id, UUID storeId);

    Optional<FbrDocument> findByStoreIdAndIntentId(UUID storeId, UUID intentId);

    Optional<FbrDocument> findByStoreIdAndSourceKindAndSaleId(UUID storeId, FbrSourceKind sourceKind, UUID saleId);

    @Query("SELECT d FROM FbrDocument d WHERE d.store.id = :storeId AND d.sale.id = :saleId ORDER BY d.createdAt DESC")
    List<FbrDocument> findAllByStoreIdAndSaleId(@Param("storeId") UUID storeId, @Param("saleId") UUID saleId);

    @Query("SELECT d FROM FbrDocument d WHERE d.store.id = :storeId AND d.sale.id = :saleId AND d.sourceKind = 'SALE'")
    Optional<FbrDocument> findSaleDocument(@Param("storeId") UUID storeId, @Param("saleId") UUID saleId);

    List<FbrDocument> findByStoreIdOrderByCreatedAtDesc(UUID storeId);

}
