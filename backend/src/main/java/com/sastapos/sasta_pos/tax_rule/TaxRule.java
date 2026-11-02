package com.sastapos.sasta_pos.tax_rule;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "tax_rules")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class TaxRule {

    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(nullable = false, unique = true, length = 100)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 50)
    private String taxType;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal rate;

    @Column(nullable = false, length = 50)
    private String calculationBasis = "VALUE";

    @Column(nullable = false)
    private Boolean appliesToUnregisteredOnly = false;

    @Column(nullable = false)
    private Boolean appliesToWithholdingAgentsOnly = false;

    @Column(nullable = false, length = 50)
    private String taxpayerCategory = "ALL";

    @Column(nullable = false)
    private LocalDate effectiveFrom;

    @Column
    private LocalDate effectiveTo;

    @Column
    private String sroReference;

    @Column(nullable = false, length = 50)
    private String jurisdiction = "FEDERAL_FBR";

    @Column(nullable = false)
    private Boolean isDefault = false;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime dateCreated;

    @LastModifiedDate
    @Column(nullable = false)
    private OffsetDateTime lastUpdated;

}

