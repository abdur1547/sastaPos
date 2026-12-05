package com.sastapos.sasta_pos.sale_item;

import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.product.TaxBasis;
import com.sastapos.sasta_pos.product.TaxClassification;
import com.sastapos.sasta_pos.sale.Sale;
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
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;


@Entity
@Table(name = "SaleItems")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class SaleItem {

    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(nullable = false)
    private String productName;

    private String sku;

    @Column(length = 50)
    private String pctCode;

    @Column(name = "uo_m", length = 100)
    private String uoM;

    @Column(precision = 18, scale = 4)
    private BigDecimal fbrQuantity;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal quantity;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false, length = 50)
    private String taxMode = "EXCLUSIVE";

    @Column(nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private TaxBasis taxBasis = TaxBasis.TRANSACTION_VALUE;

    @Column(precision = 18, scale = 2)
    private BigDecimal retailPrice;

    @Column(precision = 18, scale = 2)
    private BigDecimal taxBase;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal taxRate = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal taxableAmount;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal salesTaxRate = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal salesTaxAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal furtherTaxRate = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal furtherTaxAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal extraTaxRate = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal extraTaxAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal fedRate = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal fedAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal salesTaxWithheldRate = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal salesTaxWithheldAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal incomeTaxWithheldRate = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal incomeTaxWithheldAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal totalTaxAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal lineTotal;

    @Column(nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private TaxClassification taxClassification = TaxClassification.STANDARD_RATED;

    @Column(length = 100)
    private String sroScheduleNo;

    @Column(length = 100)
    private String sroItemSerialNo;

    @Column(columnDefinition = "text")
    private String taxDetails;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sale sale;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime dateCreated;

    @LastModifiedDate
    @Column(nullable = false)
    private OffsetDateTime lastUpdated;

}
