package com.sastapos.sasta_pos.fbr;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface FbrSubmissionJobRepository extends JpaRepository<FbrSubmissionJob, UUID> {

    Optional<FbrSubmissionJob> findByIdAndStoreId(UUID id, UUID storeId);

    Optional<FbrSubmissionJob> findByInitialIntentId(UUID initialIntentId);

    Optional<FbrSubmissionJob> findFirstByDocumentIdAndStatusIn(UUID documentId, Collection<FbrJobStatus> statuses);

    List<FbrSubmissionJob> findByDocumentIdAndStatusIn(UUID documentId, Collection<FbrJobStatus> statuses);

    List<FbrSubmissionJob> findByStoreIdAndStatus(UUID storeId, FbrJobStatus status);

    List<FbrSubmissionJob> findByStatus(FbrJobStatus status);

    @Query(value = """
            SELECT * FROM fbr_submission_jobs
            WHERE status = 'PENDING'
            ORDER BY created_at ASC
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<FbrSubmissionJob> claimPendingJobsForUpdate(@Param("limit") int limit);

    @Query(value = """
            SELECT * FROM fbr_submission_jobs
            WHERE id = :id AND status = 'PENDING'
            FOR UPDATE NOWAIT
            """, nativeQuery = true)
    Optional<FbrSubmissionJob> findPendingJobForUpdate(@Param("id") UUID id);

}
