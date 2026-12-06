package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.util.TaxValidator;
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
import jakarta.validation.constraints.Pattern;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "fbr_documents")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class FbrDocument {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "intent_id", nullable = false, unique = true)
    private FbrReportingIntent intent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private FbrSourceKind sourceKind;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id")
    private Sale sale;

    @Column
    private UUID purchaseId;

    @Column
    private UUID returnId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "original_document_id")
    private FbrDocument originalDocument;

    @Column(length = 255)
    private String originTerminalId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "original_actor_id")
    private User originalActor;

    @Column(nullable = false, columnDefinition = "text")
    private String sourceSnapshotJson;

    @Column(nullable = false, length = 64)
    private String sourceHash;

    @Column(nullable = false)
    private Integer snapshotSchemaVersion = 1;

    @Column(nullable = false, columnDefinition = "text")
    private String postingConfigJson;

    @Column(nullable = false, length = 50)
    private String contractProfile = "FBR_DI_V1_12";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private FbrEligibility eligibility;

    @Column(nullable = false, length = 50)
    private String environment = "SANDBOX";

    @Column
    @Pattern(regexp = TaxValidator.NTN_PATTERN, message = "taxpayerIdentity " + TaxValidator.NTN_MESSAGE)
    private String taxpayerIdentity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private FbrDocumentState state;

    @Column(nullable = false)
    private Integer stateVersion = 1;

    @Column(length = 255)
    private String fbrInvoiceId;

    @Column(length = 255)
    private String fbrDatedRaw;

    @Column
    private OffsetDateTime acceptedAt;

    @Column(columnDefinition = "text")
    private String actionableError;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @LastModifiedDate
    @Column(nullable = false)
    private OffsetDateTime updatedAt;

}

