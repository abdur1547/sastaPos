package com.sastapos.sasta_pos.fbr;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FbrActionCommandRepository extends JpaRepository<FbrActionCommand, UUID> {

    Optional<FbrActionCommand> findByIdAndStoreId(UUID id, UUID storeId);

    Optional<FbrActionCommand> findByReservationIdAndStoreId(UUID reservationId, UUID storeId);

    @Query("SELECT c FROM FbrActionCommand c WHERE c.document.id = :documentId AND c.reservationStatus = :status ORDER BY c.createdAt DESC")
    List<FbrActionCommand> findByDocumentIdAndReservationStatus(
            @Param("documentId") UUID documentId,
            @Param("status") FbrReservationStatus status);

    List<FbrActionCommand> findByDocumentIdOrderByCreatedAtDesc(UUID documentId);

}

