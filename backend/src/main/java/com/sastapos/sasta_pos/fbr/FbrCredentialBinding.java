package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.util.TaxValidator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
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
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Backend-only encrypted credential store.
 * Strictly excluded from PowerSync replication and public APIs.
 */
@Entity
@Table(name = "fbr_credential_bindings")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class FbrCredentialBinding {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(nullable = false)
    @Pattern(regexp = TaxValidator.NTN_PATTERN, message = "taxpayerIdentity " + TaxValidator.NTN_MESSAGE)
    private String taxpayerIdentity;

    @Column(nullable = false, length = 50)
    private String environment = "SANDBOX";

    @Column(nullable = false)
    private String secretReference;

    @Column(nullable = false, columnDefinition = "text")
    private String encryptedToken;

    @Column(nullable = false)
    private Integer keyVersion = 1;

    @Column(nullable = false)
    private Integer credentialVersion = 1;

    @Column(nullable = false)
    private Boolean active = true;

    @Column
    private OffsetDateTime expiresAt;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @LastModifiedDate
    @Column(nullable = false)
    private OffsetDateTime updatedAt;

}

