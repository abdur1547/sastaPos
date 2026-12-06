package com.sastapos.sasta_pos.customer;

import com.sastapos.sasta_pos.store.RowStatus;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.util.TaxValidator;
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
import jakarta.persistence.Table;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;


@Entity
@Table(name = "Customers")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class Customer {

    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(nullable = false)
    private String name;

    private String phoneNumber;

    @Pattern(regexp = TaxValidator.NTN_PATTERN, message = "ntn " + TaxValidator.NTN_MESSAGE)
    private String ntn;

    @Pattern(regexp = TaxValidator.STRN_PATTERN, message = "strn " + TaxValidator.STRN_MESSAGE)
    private String strn;

    @Pattern(regexp = TaxValidator.CNIC_PATTERN, message = "cnic " + TaxValidator.CNIC_MESSAGE)
    private String cnic;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private com.sastapos.sasta_pos.vendor.TaxRegistrationStatus salesTaxRegistrationStatus = com.sastapos.sasta_pos.vendor.TaxRegistrationStatus.UNREGISTERED;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private BuyerType buyerType = BuyerType.BUSINESS;

    @Column(nullable = false)
    private Boolean isWithholdingAgent = false;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private AtlStatus atlStatus = AtlStatus.ACTIVE;

    @Column(nullable = false, length = 10)
    private String provinceCode = "PB";

    @Column(columnDefinition = "text")
    private String address;

    /** Positive: customer owes the store; negative: the store owes the customer. */
    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal accountBalance = BigDecimal.ZERO.setScale(2);

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private RowStatus status = RowStatus.ACTIVE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime dateCreated;

    @LastModifiedDate
    @Column(nullable = false)
    private OffsetDateTime lastUpdated;

}
