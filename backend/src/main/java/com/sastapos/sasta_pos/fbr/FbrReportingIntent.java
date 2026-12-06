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
import jakarta.persistence.Table;
import jakarta.validation.constraints.Pattern;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "fbr_reporting_intents")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class FbrReportingIntent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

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

    @Column(length = 255)
    private String originTerminalId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "original_actor_id")
    private User originalActor;

    @Column(nullable = false)
    private UUID businessOperationId;

    @Column(nullable = false, columnDefinition = "text")
    private String sourceSnapshotJson;

    @Column(nullable = false, length = 64)
    private String sourceHash;

    @Column(nullable = false)
    private Integer snapshotSchemaVersion = 1;

    @Column(nullable = false, columnDefinition = "text")
    private String postingConfigJson;

    @Column(nullable = false)
    private Integer postingConfigVersion = 1;

    @Column
    private Long postingDispatchGeneration = 1L;

    @Column(nullable = false, length = 50)
    private String eligibilityProposal = "REPORTABLE";

    @Column(columnDefinition = "text")
    private String eligibilityReason;

    @Column(nullable = false, length = 50)
    private String environment = "SANDBOX";

    /** Seller NTN/CNIC at posting time; null for stores that are not registered with FBR. */
    @Column
    @Pattern(regexp = TaxValidator.NTN_PATTERN, message = "taxpayerIdentity " + TaxValidator.NTN_MESSAGE)
    private String taxpayerIdentity;

    /**
     * Snapshot taken at checkout: true only when the store was registered with FBR and live
     * reporting was not paused. Only intents posted with this true are ever sent to FBR.
     */
    @ColumnDefault("false")
    @Column(nullable = false)
    private Boolean reportingEnabled = false;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

}

