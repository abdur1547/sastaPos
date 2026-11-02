package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.store.Store;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "fbr_submission_jobs")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class FbrSubmissionJob {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_id", nullable = false)
    private FbrDocument document;

    @Column
    private UUID revisionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private FbrJobTrigger trigger = FbrJobTrigger.INITIAL;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "initial_intent_id", unique = true)
    private FbrReportingIntent initialIntent;

    @Column
    private UUID commandId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private FbrJobStatus status = FbrJobStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private FbrDocumentState expectedState = FbrDocumentState.READY;

    @Column(nullable = false)
    private Integer expectedStateVersion = 1;

    @Column(nullable = false)
    private Long dispatchGeneration = 1L;

    @Column(length = 255)
    private String workerId;

    @Column(length = 255)
    private String claimToken;

    @Column
    private OffsetDateTime heartbeatAt;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column
    private OffsetDateTime claimedAt;

    @Column
    private OffsetDateTime finishedAt;

    @Column(columnDefinition = "text")
    private String blockedReason;

}

