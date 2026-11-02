package com.sastapos.sasta_pos.fbr;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FbrReportingIntentRepository extends JpaRepository<FbrReportingIntent, UUID> {

    Optional<FbrReportingIntent> findByIdAndStoreId(UUID id, UUID storeId);

    Optional<FbrReportingIntent> findByStoreIdAndSourceKindAndSaleId(UUID storeId, FbrSourceKind sourceKind, UUID saleId);

    Optional<FbrReportingIntent> findByStoreIdAndBusinessOperationId(UUID storeId, UUID businessOperationId);

}

