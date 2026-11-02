package com.sastapos.sasta_pos.fbr;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FbrDocumentRepository extends JpaRepository<FbrDocument, UUID> {

    Optional<FbrDocument> findByIdAndStoreId(UUID id, UUID storeId);

    Optional<FbrDocument> findByStoreIdAndIntentId(UUID storeId, UUID intentId);

    Optional<FbrDocument> findByStoreIdAndSourceKindAndSaleId(UUID storeId, FbrSourceKind sourceKind, UUID saleId);

}

