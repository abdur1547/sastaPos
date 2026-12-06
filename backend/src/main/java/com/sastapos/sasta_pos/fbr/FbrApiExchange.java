package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.util.TaxValidator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/**
 * Backend-only immutable audit of all raw requests and responses to/from FBR.
 * Never replicated to desktop SQLite or exposed through client endpoints.
 */
@Entity
@Table(name = "fbr_api_exchanges")
@Getter
@Setter
public class FbrApiExchange {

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
    @JoinColumn(name = "job_id")
    private FbrSubmissionJob job;

    @Column
    private UUID commandId;

    @Column(nullable = false, length = 50)
    private String operationKind = "SUBMIT";

    @Column(nullable = false, length = 50)
    private String environment = "SANDBOX";

    @Column(nullable = false)
    @Pattern(regexp = TaxValidator.NTN_PATTERN, message = "taxpayerIdentity " + TaxValidator.NTN_MESSAGE)
    private String taxpayerIdentity;

    @Column(nullable = false, length = 10)
    private String method = "POST";

    @Column(nullable = false, length = 500)
    private String sanitizedUrl;

    @Column(columnDefinition = "text")
    private String sanitizedRequestHeaders;

    @Column(nullable = false, columnDefinition = "text")
    private String requestBodyText;

    @Column(nullable = false, length = 64)
    private String requestHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "credential_binding_id")
    private FbrCredentialBinding credentialBinding;

    @Column(nullable = false)
    private Integer credentialVersion = 1;

    @Column(nullable = false)
    private OffsetDateTime startedAt;

    @Column
    private OffsetDateTime finishedAt;

    @Column(length = 50)
    private String transportCertainty;

    @Column
    private Integer httpStatus;

    @Column(columnDefinition = "text")
    private String sanitizedResponseHeaders;

    @Column(columnDefinition = "text")
    private String responseBodyText;

    @Column(length = 100)
    private String transportErrorCode;

    @Column(columnDefinition = "text")
    private String transportErrorDetail;

    @Column(length = 50)
    private String outcome;

    @Column(length = 255)
    private String fbrInvoiceId;

    @Column(length = 255)
    private String fbrDatedRaw;

    @Column(columnDefinition = "text")
    private String normalizedErrorsJson;

    @Column(columnDefinition = "text")
    private String itemResultsJson;

}

