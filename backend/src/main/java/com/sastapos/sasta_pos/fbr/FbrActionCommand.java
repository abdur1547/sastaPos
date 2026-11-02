package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "fbr_action_commands")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class FbrActionCommand {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_id")
    private FbrDocument document;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "intent_id")
    private FbrReportingIntent intent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private FbrAction action;

    @Column
    private Integer expectedStateVersion;

    @Column
    private UUID targetAttemptId;

    @Column
    private UUID targetRevisionId;

    @Column(columnDefinition = "text")
    private String payloadJson;

    @Column(length = 64)
    private String payloadHash;

    @Column(columnDefinition = "text")
    private String reason;

    @Column(columnDefinition = "text")
    private String evidenceJson;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    private User actor;

    @Column(length = 255)
    private String terminalId;

    @Column
    private UUID businessOperationId;

    @Column
    private Integer operationSequence;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private FbrReceiptStatus receiptStatus = FbrReceiptStatus.QUEUED;

    @Column(length = 50)
    private String receiptCode;

    @Column(columnDefinition = "text")
    private String receiptMessage;

    @Column
    private Integer resultStateVersion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "result_job_id")
    private FbrSubmissionJob resultJob;

    @Column
    private OffsetDateTime processedAt;

    @Column
    private UUID reservationId;

    @Column
    private Integer reservedDocumentVersion;

    @Column
    private UUID reservedOperationId;

    @Enumerated(EnumType.STRING)
    @Column(length = 50)
    private FbrReservationStatus reservationStatus;

}

