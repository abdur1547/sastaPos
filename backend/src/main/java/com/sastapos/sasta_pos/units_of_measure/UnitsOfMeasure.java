package com.sastapos.sasta_pos.units_of_measure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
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
@Table(name = "UnitsOfMeasures")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class UnitsOfMeasure {

    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(nullable = false, unique = true)
    private String name;

    @Column(nullable = false, unique = true)
    private String code;

    @Column(nullable = false)
    private Boolean allowsFraction;

    @Column(nullable = false)
    private Boolean isActive;

    @Column(length = 20)
    private String fbrUomCode;

    @Column(length = 100)
    private String fbrUomDescription;

    @Column(nullable = false)
    private Boolean isFbrStandard = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "base_unit_id")
    private UnitsOfMeasure baseUnit;

    @Column(nullable = false, precision = 18, scale = 6)
    private BigDecimal conversionFactor = BigDecimal.ONE.setScale(6);

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime dateCreated;

    @LastModifiedDate
    @Column(nullable = false)
    private OffsetDateTime lastUpdated;

}
