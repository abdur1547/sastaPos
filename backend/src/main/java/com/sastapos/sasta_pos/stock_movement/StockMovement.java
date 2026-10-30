package com.sastapos.sasta_pos.stock_movement;

import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.sale_item.SaleItem;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.user.User;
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
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;


@Entity
@Table(name = "StockMovements")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class StockMovement {

    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private StockMovementType type;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal quantity;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal quantityBefore;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal quantityAfter;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Enumerated(EnumType.STRING)
    private StockMovementReason reason;

    @Column(precision = 18, scale = 6)
    private BigDecimal unitCost;

    @Column(precision = 18, scale = 2)
    private BigDecimal valueChange;

    @Column(precision = 18, scale = 2)
    private BigDecimal inventoryValueBefore;

    @Column(precision = 18, scale = 2)
    private BigDecimal inventoryValueAfter;

    @Column(precision = 18, scale = 6)
    private BigDecimal averageCostBefore;

    @Column(precision = 18, scale = 6)
    private BigDecimal averageCostAfter;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private CostStatus costStatus = CostStatus.UNKNOWN;

    @Column(name = "reversal_of_movement_id")
    private UUID reversalOfMovementId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id")
    private Sale sale;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_item_id")
    private SaleItem saleItem;

    @Column(name = "purchase_id")
    private UUID purchaseId;

    @Column(name = "purchase_item_id")
    private UUID purchaseItemId;

    @Column(name = "return_id")
    private UUID returnId;

    @Column(name = "return_item_id")
    private UUID returnItemId;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime dateCreated;

    @LastModifiedDate
    @Column(nullable = false)
    private OffsetDateTime lastUpdated;

}
