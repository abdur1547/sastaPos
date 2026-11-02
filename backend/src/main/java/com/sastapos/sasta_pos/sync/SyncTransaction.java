package com.sastapos.sasta_pos.sync;

import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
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
@Table(name = "sync_transactions")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class SyncTransaction {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String terminalId;

    @Column(nullable = false)
    private Integer sequenceNumber;

    @Column(nullable = false, length = 50)
    private String operationType;

    @Column(nullable = false, length = 64)
    private String payloadHash;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime appliedAt;

}

