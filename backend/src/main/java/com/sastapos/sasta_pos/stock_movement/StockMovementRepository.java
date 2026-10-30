package com.sastapos.sasta_pos.stock_movement;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;


public interface StockMovementRepository
        extends JpaRepository<StockMovement, UUID>, JpaSpecificationExecutor<StockMovement> {

    void deleteByProductId(UUID productId);

    StockMovement findFirstByStoreId(UUID id);

    Optional<StockMovement> findFirstBySaleItemId(UUID saleItemId);

    Optional<StockMovement> findByIdAndStoreId(UUID id, UUID storeId);

}
