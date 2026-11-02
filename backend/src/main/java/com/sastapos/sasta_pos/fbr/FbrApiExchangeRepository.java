package com.sastapos.sasta_pos.fbr;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FbrApiExchangeRepository extends JpaRepository<FbrApiExchange, UUID> {

    List<FbrApiExchange> findByStoreId(UUID storeId);

    List<FbrApiExchange> findByDocumentId(UUID documentId);

    Optional<FbrApiExchange> findByJobId(UUID jobId);

}

