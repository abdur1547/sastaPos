package com.sastapos.sasta_pos.stock_movement;

import com.sastapos.sasta_pos.customer.Customer;
import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementFilter;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

public final class StockMovementSpecifications {

    private static final List<StockMovementType> IN_TYPES = List.of(
            StockMovementType.STOCK_IN,
            StockMovementType.PURCHASE,
            StockMovementType.SALE_RETURN,
            StockMovementType.ADJUSTMENT_IN
    );

    private static final List<StockMovementType> OUT_TYPES = List.of(
            StockMovementType.SALE,
            StockMovementType.PURCHASE_RETURN,
            StockMovementType.ADJUSTMENT_OUT
    );

    private StockMovementSpecifications() {
    }

    public static Specification<StockMovement> forStore(final UUID storeId, final StockMovementFilter filter) {
        return (root, query, cb) -> {
            final List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("store").get("id"), storeId));

            if (filter.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), filter.from()));
            }
            if (filter.to() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("occurredAt"), filter.to()));
            }

            final Join<StockMovement, Product> productJoin = root.join("product", JoinType.INNER);

            if (filter.productId() != null) {
                predicates.add(cb.equal(productJoin.get("id"), filter.productId()));
            }
            if (filter.unitOfMeasureId() != null) {
                predicates.add(cb.equal(productJoin.get("unitsOfMeasure").get("id"), filter.unitOfMeasureId()));
            }
            if (filter.productStatus() != null) {
                predicates.add(cb.equal(productJoin.get("status"), filter.productStatus()));
            }

            if (!isEmpty(filter.type())) {
                predicates.add(root.get("type").in(filter.type()));
            }

            if (StringUtils.hasText(filter.direction())) {
                final String dir = filter.direction().trim().toUpperCase(Locale.ROOT);
                if ("IN".equals(dir)) {
                    predicates.add(root.get("type").in(IN_TYPES));
                } else if ("OUT".equals(dir)) {
                    predicates.add(root.get("type").in(OUT_TYPES));
                }
            }

            if (filter.reason() != null) {
                predicates.add(cb.equal(root.get("reason"), filter.reason()));
            }

            final Join<StockMovement, Sale> saleJoin = root.join("sale", JoinType.LEFT);

            if (filter.saleId() != null) {
                predicates.add(cb.equal(saleJoin.get("id"), filter.saleId()));
            }
            if (filter.purchaseId() != null) {
                predicates.add(cb.equal(root.get("purchaseId"), filter.purchaseId()));
            }
            if (filter.returnId() != null) {
                predicates.add(cb.equal(root.get("returnId"), filter.returnId()));
            }
            if (filter.userId() != null) {
                predicates.add(cb.equal(root.get("user").get("id"), filter.userId()));
            }
            if (filter.customerId() != null) {
                final Join<Sale, Customer> customerJoin = saleJoin.join("customer", JoinType.LEFT);
                predicates.add(cb.equal(customerJoin.get("id"), filter.customerId()));
            }

            if (filter.isReversal() != null) {
                predicates.add(filter.isReversal()
                        ? cb.isNotNull(root.get("reversalOfMovementId"))
                        : cb.isNull(root.get("reversalOfMovementId")));
            }

            if (StringUtils.hasText(filter.source())) {
                final String src = filter.source().trim().toUpperCase(Locale.ROOT);
                switch (src) {
                    case "SALE" -> {
                        predicates.add(cb.isNotNull(root.get("sale")));
                        predicates.add(cb.isNull(root.get("returnId")));
                    }
                    case "PURCHASE" -> {
                        predicates.add(cb.isNotNull(root.get("purchaseId")));
                        predicates.add(cb.isNull(root.get("returnId")));
                    }
                    case "RETURN" -> predicates.add(cb.or(
                            cb.isNotNull(root.get("returnId")),
                            root.get("type").in(StockMovementType.SALE_RETURN, StockMovementType.PURCHASE_RETURN)
                    ));
                    case "MANUAL" -> {
                        predicates.add(cb.isNull(root.get("sale")));
                        predicates.add(cb.isNull(root.get("purchaseId")));
                        predicates.add(cb.isNull(root.get("returnId")));
                    }
                    default -> {}
                }
            }

            if (filter.costStatus() != null) {
                predicates.add(cb.equal(root.get("costStatus"), filter.costStatus()));
            }

            if (filter.minQuantity() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("quantity"), filter.minQuantity()));
            }
            if (filter.maxQuantity() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("quantity"), filter.maxQuantity()));
            }

            if (filter.minQuantityBefore() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("quantityBefore"), filter.minQuantityBefore()));
            }
            if (filter.maxQuantityBefore() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("quantityBefore"), filter.maxQuantityBefore()));
            }

            if (filter.minQuantityAfter() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("quantityAfter"), filter.minQuantityAfter()));
            }
            if (filter.maxQuantityAfter() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("quantityAfter"), filter.maxQuantityAfter()));
            }

            // Numeric cost filter: unknown costs do not match numeric cost ranges
            if (filter.minUnitCost() != null) {
                predicates.add(cb.equal(root.get("costStatus"), CostStatus.KNOWN));
                predicates.add(cb.greaterThanOrEqualTo(root.get("unitCost"), filter.minUnitCost()));
            }
            if (filter.maxUnitCost() != null) {
                predicates.add(cb.equal(root.get("costStatus"), CostStatus.KNOWN));
                predicates.add(cb.lessThanOrEqualTo(root.get("unitCost"), filter.maxUnitCost()));
            }

            if (filter.minValueChange() != null) {
                predicates.add(cb.isNotNull(root.get("valueChange")));
                predicates.add(cb.greaterThanOrEqualTo(root.get("valueChange"), filter.minValueChange()));
            }
            if (filter.maxValueChange() != null) {
                predicates.add(cb.isNotNull(root.get("valueChange")));
                predicates.add(cb.lessThanOrEqualTo(root.get("valueChange"), filter.maxValueChange()));
            }

            if (filter.minInventoryValueAfter() != null) {
                predicates.add(cb.isNotNull(root.get("inventoryValueAfter")));
                predicates.add(cb.greaterThanOrEqualTo(root.get("inventoryValueAfter"), filter.minInventoryValueAfter()));
            }
            if (filter.maxInventoryValueAfter() != null) {
                predicates.add(cb.isNotNull(root.get("inventoryValueAfter")));
                predicates.add(cb.lessThanOrEqualTo(root.get("inventoryValueAfter"), filter.maxInventoryValueAfter()));
            }

            if (StringUtils.hasText(filter.invoiceNumber())) {
                final String pattern = "%" + escapeLike(filter.invoiceNumber().trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.like(cb.lower(saleJoin.get("invoiceNumber")), pattern, '\\'));
            }

            if (StringUtils.hasText(filter.search())) {
                final String pattern = "%" + escapeLike(filter.search().trim().toLowerCase(Locale.ROOT)) + "%";
                final Join<Sale, Customer> customerJoin = saleJoin.join("customer", JoinType.LEFT);
                predicates.add(cb.or(
                        cb.like(cb.lower(productJoin.get("name")), pattern, '\\'),
                        cb.like(cb.lower(productJoin.get("sku")), pattern, '\\'),
                        cb.like(cb.lower(productJoin.get("barcode")), pattern, '\\'),
                        cb.like(cb.lower(productJoin.get("pctCode")), pattern, '\\'),
                        cb.like(cb.lower(saleJoin.get("invoiceNumber")), pattern, '\\'),
                        cb.like(cb.lower(customerJoin.get("name")), pattern, '\\'),
                        cb.like(cb.lower(root.get("description")), pattern, '\\')
                ));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static boolean isEmpty(final Collection<?> values) {
        return values == null || values.isEmpty();
    }

    private static String escapeLike(final String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}

