package com.sastapos.sasta_pos.sync;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SyncTransactionRepository extends JpaRepository<SyncTransaction, UUID> {

    Optional<SyncTransaction> findByIdAndStoreId(UUID id, UUID storeId);

    Optional<SyncTransaction> findByStoreIdAndTerminalIdAndSequenceNumber(UUID storeId, String terminalId, Integer sequenceNumber);

}

