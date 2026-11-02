package com.sastapos.sasta_pos.fbr;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FbrSubmissionJobRepository extends JpaRepository<FbrSubmissionJob, UUID> {

    Optional<FbrSubmissionJob> findByIdAndStoreId(UUID id, UUID storeId);

    Optional<FbrSubmissionJob> findByInitialIntentId(UUID initialIntentId);

    Optional<FbrSubmissionJob> findFirstByDocumentIdAndStatusIn(UUID documentId, Collection<FbrJobStatus> statuses);

    List<FbrSubmissionJob> findByStoreIdAndStatus(UUID storeId, FbrJobStatus status);

}

