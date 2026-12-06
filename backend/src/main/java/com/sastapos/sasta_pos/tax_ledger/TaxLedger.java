package com.sastapos.sasta_pos.tax_ledger;

import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.util.TaxValidator;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "tax_ledgers")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class TaxLedger {

    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "tax_period", nullable = false, length = 7)
    private String taxPeriod;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 50)
    private TaxLedgerTransactionType transactionType;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, length = 20)
    private TaxLedgerDirection direction;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Column(name = "document_item_id")
    private UUID documentItemId;

    @Column(name = "invoice_number", nullable = false)
    private String invoiceNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, length = 50)
    private PartyType partyType;

    @Column(name = "party_id")
    private UUID partyId;

    @Column(name = "party_name")
    private String partyName;

    @Column(name = "party_ntn", length = 50)
    @Pattern(regexp = TaxValidator.NTN_PATTERN, message = "partyNtn " + TaxValidator.NTN_MESSAGE)
    private String partyNtn;

    @Column(name = "party_strn", length = 50)
    @Pattern(regexp = TaxValidator.STRN_PATTERN, message = "partyStrn " + TaxValidator.STRN_MESSAGE)
    private String partyStrn;

    @Column(name = "party_cnic", length = 50)
    @Pattern(regexp = TaxValidator.CNIC_PATTERN, message = "partyCnic " + TaxValidator.CNIC_MESSAGE)
    private String partyCnic;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_registration_status", nullable = false, length = 50)
    private TaxRegistrationStatus partyRegistrationStatus;

    @Column(name = "tax_type", nullable = false, length = 50)
    private String taxType;

    @Column(name = "tax_rate", nullable = false, precision = 18, scale = 4)
    private BigDecimal taxRate;

    @Column(name = "taxable_base", nullable = false, precision = 18, scale = 2)
    private BigDecimal taxableBase;

    @Column(name = "tax_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal taxAmount;

    @Column(name = "is_recoverable", nullable = false)
    private Boolean isRecoverable = true;

    @Column(name = "is_inadmissible", nullable = false)
    private Boolean isInadmissible = false;

    @Column(name = "inadmissible_reason", columnDefinition = "text")
    private String inadmissibleReason;

    @Column(name = "reversal_of_tax_entry_id")
    private UUID reversalOfTaxEntryId;

    @Column(name = "pct_code", length = 50)
    private String pctCode;

    @Column(name = "party_province", length = 10)
    private String partyProvince;

    @Column(name = "buyer_type", length = 50)
    private String buyerType;

    @Column(name = "sale_type", length = 50)
    private String saleType;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "date_created", nullable = false, updatable = false)
    private OffsetDateTime dateCreated;

    @Column(name = "last_updated", nullable = false)
    private OffsetDateTime lastUpdated;

    @PrePersist
    public void prePersist() {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (dateCreated == null) {
            dateCreated = now;
        }
        if (lastUpdated == null) {
            lastUpdated = now;
        }
        if (occurredAt == null) {
            occurredAt = now;
        }
    }

    @PreUpdate
    public void preUpdate() {
        lastUpdated = OffsetDateTime.now(ZoneOffset.UTC);
    }
}

