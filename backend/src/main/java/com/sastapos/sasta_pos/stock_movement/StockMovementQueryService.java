package com.sastapos.sasta_pos.stock_movement;

import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.product.ProductRepository;
import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.stock_movement.dto.ProductHistorySummaryDTO;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementActorDTO;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementFilter;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementListItemDTO;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementPageResponse;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementProductDTO;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementSourceDTO;
import com.sastapos.sasta_pos.stock_movement.dto.StockMovementSummaryDTO;
import com.sastapos.sasta_pos.stock_movement.dto.UnitQuantitySummaryDTO;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasure;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.util.NotFoundException;
import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class StockMovementQueryService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final StockMovementRepository stockMovementRepository;
    private final ProductRepository productRepository;

    @Transactional(readOnly = true)
    public StockMovementPageResponse findAll(final User user, final StockMovementFilter filter,
                                             final int page, final int size, final String sortBy, final String sortDir) {
        final UUID storeId = requireStoreId(user);
        final int pageSize = Math.clamp(size <= 0 ? DEFAULT_PAGE_SIZE : size, 1, MAX_PAGE_SIZE);
        final int pageNumber = Math.max(page, 0);

        final Sort sort = buildSort(sortBy, sortDir);
        final PageRequest pageRequest = PageRequest.of(pageNumber, pageSize, sort);
        final Specification<StockMovement> spec = StockMovementSpecifications.forStore(storeId, filter);

        final Page<StockMovement> result = stockMovementRepository.findAll(spec, pageRequest);
        final Page<StockMovementListItemDTO> mapped = result.map(this::mapToListItemDTO);
        return StockMovementPageResponse.of(mapped);
    }

    @Transactional(readOnly = true)
    public StockMovementSummaryDTO summarize(final User user, final StockMovementFilter filter) {
        final UUID storeId = requireStoreId(user);
        final Specification<StockMovement> spec = StockMovementSpecifications.forStore(storeId, filter);
        final List<StockMovement> movements = stockMovementRepository.findAll(spec);

        long movementCount = movements.size();
        final Map<String, Long> countsPerType = new LinkedHashMap<>();
        for (final StockMovementType type : StockMovementType.values()) {
            countsPerType.put(type.name(), 0L);
        }

        final Map<UUID, UnitAccumulator> unitAccumulators = new LinkedHashMap<>();
        BigDecimal inventoryValueIn = ZERO_MONEY;
        BigDecimal inventoryValueOut = ZERO_MONEY;
        long unknownCostCount = 0;

        for (final StockMovement m : movements) {
            final String typeName = m.getType().name();
            countsPerType.put(typeName, countsPerType.getOrDefault(typeName, 0L) + 1L);

            final UnitsOfMeasure unit = m.getProduct().getUnitsOfMeasure();
            final UnitAccumulator acc = unitAccumulators.computeIfAbsent(unit.getId(),
                    id -> new UnitAccumulator(unit.getId(), unit.getName(), unit.getCode()));

            final boolean isIn = isInDirection(m.getType());
            if (isIn) {
                acc.quantityIn = acc.quantityIn.add(m.getQuantity());
            } else {
                acc.quantityOut = acc.quantityOut.add(m.getQuantity());
            }

            if (m.getCostStatus() == CostStatus.UNKNOWN) {
                unknownCostCount++;
            } else if (m.getValueChange() != null) {
                if (m.getValueChange().compareTo(BigDecimal.ZERO) >= 0) {
                    inventoryValueIn = inventoryValueIn.add(m.getValueChange());
                } else {
                    inventoryValueOut = inventoryValueOut.add(m.getValueChange().abs());
                }
            }
        }

        final List<UnitQuantitySummaryDTO> quantitiesByUnit = new ArrayList<>();
        for (final UnitAccumulator acc : unitAccumulators.values()) {
            quantitiesByUnit.add(new UnitQuantitySummaryDTO(
                    acc.unitId,
                    acc.unitName,
                    acc.unitCode,
                    acc.quantityIn.setScale(2, RoundingMode.HALF_UP),
                    acc.quantityOut.setScale(2, RoundingMode.HALF_UP),
                    acc.quantityIn.subtract(acc.quantityOut).setScale(2, RoundingMode.HALF_UP)
            ));
        }

        final BigDecimal netInventoryValue = inventoryValueIn.subtract(inventoryValueOut)
                .setScale(2, RoundingMode.HALF_UP);

        ProductHistorySummaryDTO productHistory = null;
        if (filter.productId() != null) {
            productHistory = buildProductHistory(storeId, filter.productId(), filter.from(), filter.to());
        }

        return new StockMovementSummaryDTO(
                movementCount,
                countsPerType,
                quantitiesByUnit,
                inventoryValueIn.setScale(2, RoundingMode.HALF_UP),
                inventoryValueOut.setScale(2, RoundingMode.HALF_UP),
                netInventoryValue,
                unknownCostCount,
                productHistory,
                Collections.emptyList()
        );
    }

    @Transactional(readOnly = true)
    public StockMovementPageResponse getProductStockMovements(final User user, final UUID routeProductId,
                                                              final StockMovementFilter filter,
                                                              final int page, final int size,
                                                              final String sortBy, final String sortDir) {
        if (filter.productId() != null && !filter.productId().equals(routeProductId)) {
            throw new BadRequestException("conflicting productId is rejected: route id " + routeProductId
                    + " does not match query productId " + filter.productId());
        }
        final StockMovementFilter fixedFilter = withProductId(filter, routeProductId);
        return findAll(user, fixedFilter, page, size, sortBy, sortDir);
    }

    @Transactional(readOnly = true)
    public byte[] exportReport(final User user, final String fromDateStr, final String toDateStr,
                               final String format, final StockMovementFilter filter) {
        final UUID storeId = requireStoreId(user);
        final Store store = user.getStore();

        final LocalDate fromDate = parseLocalDate(fromDateStr, "from_date");
        final LocalDate toDate = parseLocalDate(toDateStr, "to_date");
        if (fromDate.isAfter(toDate)) {
            throw new BadRequestException("from_date must be less than or equal to to_date");
        }

        final String fmt = format == null ? "" : format.trim().toUpperCase(Locale.ROOT);
        if (!"CSV".equals(fmt) && !"PDF".equals(fmt)) {
            throw new BadRequestException("format must be CSV or PDF");
        }

        final ZoneId storeZone = parseStoreZone(store.getTimezone());
        final OffsetDateTime fromUtc = fromDate.atStartOfDay(storeZone).toOffsetDateTime();
        final OffsetDateTime toUtc = toDate.plusDays(1).atStartOfDay(storeZone).toOffsetDateTime();

        final StockMovementFilter reportFilter = withDateRange(filter, fromUtc, toUtc);
        final Specification<StockMovement> spec = StockMovementSpecifications.forStore(storeId, reportFilter);
        final Sort sort = Sort.by(Sort.Direction.ASC, "occurredAt").and(Sort.by(Sort.Direction.ASC, "id"));
        final List<StockMovement> movements = stockMovementRepository.findAll(spec, sort);

        final StockMovementSummaryDTO summary = summarize(user, reportFilter);

        if ("CSV".equals(fmt)) {
            return generateCsv(store, fromDateStr, toDateStr, filter, movements, summary);
        } else {
            return generatePdf(store, fromDateStr, toDateStr, filter, movements, summary);
        }
    }

    private ProductHistorySummaryDTO buildProductHistory(final UUID storeId, final UUID productId,
                                                         final OffsetDateTime from, final OffsetDateTime to) {
        final Product product = productRepository.findByIdAndStoreId(productId, storeId).orElse(null);
        if (product == null) {
            return null;
        }

        final List<StockMovement> allEvents = stockMovementRepository.findAll(
                (root, query, cb) -> cb.and(
                        cb.equal(root.get("store").get("id"), storeId),
                        cb.equal(root.get("product").get("id"), productId)
                ),
                Sort.by(Sort.Direction.ASC, "occurredAt").and(Sort.by(Sort.Direction.ASC, "id"))
        );

        BigDecimal openingQty = null;
        BigDecimal closingQty = null;
        BigDecimal openingVal = null;
        BigDecimal closingVal = null;

        if (from != null || to != null) {
            BigDecimal runningQty = BigDecimal.ZERO;
            BigDecimal runningVal = BigDecimal.ZERO;
            boolean hadOpening = false;

            for (final StockMovement ev : allEvents) {
                if (from != null && ev.getOccurredAt().isBefore(from)) {
                    runningQty = ev.getQuantityAfter();
                    if (ev.getInventoryValueAfter() != null) {
                        runningVal = ev.getInventoryValueAfter();
                        hadOpening = true;
                    }
                }
            }
            if (from != null) {
                openingQty = runningQty.setScale(2, RoundingMode.HALF_UP);
                openingVal = hadOpening ? runningVal.setScale(2, RoundingMode.HALF_UP) : null;
            }

            for (final StockMovement ev : allEvents) {
                if (to != null && !ev.getOccurredAt().isAfter(to)) {
                    closingQty = ev.getQuantityAfter().setScale(2, RoundingMode.HALF_UP);
                    if (ev.getInventoryValueAfter() != null) {
                        closingVal = ev.getInventoryValueAfter().setScale(2, RoundingMode.HALF_UP);
                    }
                }
            }
        }

        return new ProductHistorySummaryDTO(
                product.getId(),
                product.getName(),
                product.getStockQuantity() == null ? BigDecimal.ZERO : product.getStockQuantity().setScale(2, RoundingMode.HALF_UP),
                product.getInventoryValue() == null ? null : product.getInventoryValue().setScale(2, RoundingMode.HALF_UP),
                product.getAverageCost() == null ? null : product.getAverageCost().setScale(6, RoundingMode.HALF_UP),
                openingQty,
                closingQty,
                openingVal,
                closingVal
        );
    }

    public StockMovementListItemDTO mapToListItemDTO(final StockMovement movement) {
        final StockMovementListItemDTO dto = new StockMovementListItemDTO();
        dto.setId(movement.getId());
        dto.setOccurredAt(movement.getOccurredAt() != null ? movement.getOccurredAt() : movement.getDateCreated());
        dto.setType(movement.getType());

        final boolean isIn = isInDirection(movement.getType());
        dto.setDirection(isIn ? "IN" : "OUT");
        dto.setMovementLabel(resolveMovementLabel(movement));
        dto.setQuantity(movement.getQuantity());

        if (isIn) {
            dto.setQuantityIn(movement.getQuantity());
            dto.setQuantityOut(null);
        } else {
            dto.setQuantityIn(null);
            dto.setQuantityOut(movement.getQuantity());
        }

        dto.setQuantityBefore(movement.getQuantityBefore());
        dto.setQuantityAfter(movement.getQuantityAfter());
        dto.setUnitCost(movement.getUnitCost());
        dto.setValueChange(movement.getValueChange());
        dto.setInventoryValueBefore(movement.getInventoryValueBefore());
        dto.setInventoryValueAfter(movement.getInventoryValueAfter());
        dto.setAverageCostBefore(movement.getAverageCostBefore());
        dto.setAverageCostAfter(movement.getAverageCostAfter());
        dto.setCostStatus(movement.getCostStatus());
        dto.setDescription(movement.getDescription());
        dto.setReason(movement.getReason());
        dto.setReversalOfMovementId(movement.getReversalOfMovementId());
        dto.setIsReversal(movement.getReversalOfMovementId() != null);
        dto.setSyncStatus("SYNCED");

        final Product p = movement.getProduct();
        final UnitsOfMeasure u = p.getUnitsOfMeasure();
        dto.setProduct(new StockMovementProductDTO(
                p.getId(),
                p.getName(),
                p.getSku(),
                p.getBarcode(),
                p.getPctCode(),
                p.getStatus(),
                new StockMovementProductDTO.UnitSummary(u.getId(), u.getName(), u.getCode(), u.getAllowsFraction())
        ));

        if (movement.getSale() != null) {
            final Sale s = movement.getSale();
            dto.setSource(new StockMovementSourceDTO(
                    "SALE",
                    s.getId(),
                    s.getInvoiceNumber(),
                    null,
                    s.getCustomer() != null ? s.getCustomer().getName() : null,
                    s.getCustomer() != null ? "CUSTOMER" : null
            ));
        } else if (movement.getPurchaseId() != null) {
            dto.setSource(new StockMovementSourceDTO(
                    "PURCHASE",
                    movement.getPurchaseId(),
                    null,
                    null,
                    null,
                    "VENDOR"
            ));
        } else if (movement.getReturnId() != null) {
            dto.setSource(new StockMovementSourceDTO(
                    "RETURN",
                    movement.getReturnId(),
                    null,
                    null,
                    null,
                    null
            ));
        } else {
            dto.setSource(new StockMovementSourceDTO(
                    "MANUAL",
                    null,
                    null,
                    null,
                    null,
                    null
            ));
        }

        if (movement.getUser() != null) {
            dto.setActor(new StockMovementActorDTO(movement.getUser().getId(), movement.getUser().getName()));
        } else if (movement.getSale() != null && movement.getSale().getUser() != null) {
            dto.setActor(new StockMovementActorDTO(movement.getSale().getUser().getId(), movement.getSale().getUser().getName()));
        }

        return dto;
    }

    private static String resolveMovementLabel(final StockMovement movement) {
        final StockMovementType type = movement.getType();
        final boolean isReversal = movement.getReversalOfMovementId() != null;

        if (type == StockMovementType.SALE_RETURN) {
            return isReversal ? "Sale void reversal" : "Sale return";
        }
        if (type == StockMovementType.PURCHASE_RETURN) {
            return isReversal ? "Purchase void reversal" : "Purchase return";
        }
        if (type == StockMovementType.SALE) {
            return "Sale";
        }
        if (type == StockMovementType.PURCHASE) {
            return "Purchase";
        }
        if (type == StockMovementType.ADJUSTMENT_IN) {
            if (movement.getReason() == StockMovementReason.RESTOCK) {
                return "Restock";
            }
            if (movement.getReason() == StockMovementReason.OPENING_STOCK) {
                return "Opening stock";
            }
            if (movement.getReason() == StockMovementReason.STOCKTAKE) {
                return "Stocktake (+)";
            }
            return "Adjustment in";
        }
        if (type == StockMovementType.ADJUSTMENT_OUT) {
            if (movement.getReason() == StockMovementReason.DAMAGE) {
                return "Damage write-off";
            }
            if (movement.getReason() == StockMovementReason.LOSS) {
                return "Loss write-off";
            }
            if (movement.getReason() == StockMovementReason.STOCKTAKE) {
                return "Stocktake (-)";
            }
            return "Adjustment out";
        }
        if (type == StockMovementType.STOCK_IN) {
            return "Opening stock";
        }
        return type.name();
    }

    private static boolean isInDirection(final StockMovementType type) {
        return type == StockMovementType.PURCHASE
                || type == StockMovementType.SALE_RETURN
                || type == StockMovementType.ADJUSTMENT_IN
                || type == StockMovementType.STOCK_IN;
    }

    private static Sort buildSort(final String sortBy, final String sortDir) {
        final Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        final String field = StringUtils.hasText(sortBy) ? sortBy.trim() : "occurredAt";

        final Sort primarySort = switch (field) {
            case "productName" -> Sort.by(direction, "product.name");
            case "type" -> Sort.by(direction, "type");
            case "quantity" -> Sort.by(direction, "quantity");
            case "quantityAfter" -> Sort.by(direction, "quantityAfter");
            case "unitCost" -> Sort.by(direction, "unitCost");
            case "valueChange" -> Sort.by(direction, "valueChange");
            case "inventoryValueAfter" -> Sort.by(direction, "inventoryValueAfter");
            default -> Sort.by(direction, "occurredAt");
        };

        return primarySort.and(Sort.by(direction, "id"));
    }

    private static UUID requireStoreId(final User user) {
        if (user == null || user.getStore() == null || user.getStore().getId() == null) {
            throw new NotFoundException("Store not found for authenticated user");
        }
        return user.getStore().getId();
    }

    private static LocalDate parseLocalDate(final String dateStr, final String paramName) {
        if (!StringUtils.hasText(dateStr)) {
            throw new BadRequestException(paramName + " is required");
        }
        try {
            return LocalDate.parse(dateStr.trim());
        } catch (final Exception ex) {
            throw new BadRequestException(paramName + " must be a valid date in YYYY-MM-DD format");
        }
    }

    private static ZoneId parseStoreZone(final String tz) {
        if (StringUtils.hasText(tz)) {
            try {
                return ZoneId.of(tz.trim());
            } catch (final Exception ignored) {}
        }
        return ZoneId.of("Asia/Karachi");
    }

    private static StockMovementFilter withProductId(final StockMovementFilter f, final UUID productId) {
        return new StockMovementFilter(
                f.from(), f.to(), productId, f.unitOfMeasureId(), f.type(), f.direction(),
                f.reason(), f.saleId(), f.purchaseId(), f.returnId(), f.customerId(), f.vendorId(),
                f.userId(), f.isReversal(), f.source(), f.productStatus(), f.costStatus(),
                f.minQuantity(), f.maxQuantity(), f.minQuantityBefore(), f.maxQuantityBefore(),
                f.minQuantityAfter(), f.maxQuantityAfter(), f.minUnitCost(), f.maxUnitCost(),
                f.minValueChange(), f.maxValueChange(), f.minInventoryValueAfter(), f.maxInventoryValueAfter(),
                f.invoiceNumber(), f.supplierInvoiceNumber(), f.search()
        );
    }

    private static StockMovementFilter withDateRange(final StockMovementFilter f, final OffsetDateTime from, final OffsetDateTime to) {
        return new StockMovementFilter(
                from, to, f.productId(), f.unitOfMeasureId(), f.type(), f.direction(),
                f.reason(), f.saleId(), f.purchaseId(), f.returnId(), f.customerId(), f.vendorId(),
                f.userId(), f.isReversal(), f.source(), f.productStatus(), f.costStatus(),
                f.minQuantity(), f.maxQuantity(), f.minQuantityBefore(), f.maxQuantityBefore(),
                f.minQuantityAfter(), f.maxQuantityAfter(), f.minUnitCost(), f.maxUnitCost(),
                f.minValueChange(), f.maxValueChange(), f.minInventoryValueAfter(), f.maxInventoryValueAfter(),
                f.invoiceNumber(), f.supplierInvoiceNumber(), f.search()
        );
    }

    private byte[] generateCsv(final Store store, final String fromDateStr, final String toDateStr,
                               final StockMovementFilter filter, final List<StockMovement> movements,
                               final StockMovementSummaryDTO summary) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (final PrintWriter pw = new PrintWriter(out, true, StandardCharsets.UTF_8)) {
            // Header
            pw.println("Store: " + csvEscape(store.getName()));
            pw.println("NTN: " + csvEscape(store.getNtn()));
            if (StringUtils.hasText(store.getAddress())) {
                pw.println("Address: " + csvEscape(store.getAddress()));
            }
            pw.println("Report: Inventory Movement Report");
            pw.println("Date range: " + fromDateStr + " to " + toDateStr);
            pw.println("Printed at: " + OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            pw.println();

            // Applied filters
            final List<String> applied = new ArrayList<>();
            if (filter.productId() != null) applied.add("Product ID: " + filter.productId());
            if (filter.type() != null && !filter.type().isEmpty()) applied.add("Types: " + filter.type());
            if (StringUtils.hasText(filter.direction())) applied.add("Direction: " + filter.direction());
            if (filter.reason() != null) applied.add("Reason: " + filter.reason());
            if (filter.costStatus() != null) applied.add("Cost status: " + filter.costStatus());
            if (StringUtils.hasText(filter.search())) applied.add("Search: " + filter.search());
            if (!applied.isEmpty()) {
                pw.println("Applied Filters:");
                for (final String filterLine : applied) {
                    pw.println("  - " + csvEscape(filterLine));
                }
                pw.println();
            }

            // Table columns
            pw.println("Posting Time,Product,SKU,Barcode,Unit,Movement Label,Direction,Qty In,Qty Out,Qty Before,Qty After,Unit Cost,Value Change,Value After,Source Invoice,Party,Staff,Description,Reversal");

            for (final StockMovement m : movements) {
                final StockMovementListItemDTO dto = mapToListItemDTO(m);
                pw.println(String.join(",",
                        csvEscape(dto.getOccurredAt().toString()),
                        csvEscape(dto.getProduct().getName()),
                        csvEscape(dto.getProduct().getSku() == null ? "" : dto.getProduct().getSku()),
                        csvEscape(dto.getProduct().getBarcode() == null ? "" : dto.getProduct().getBarcode()),
                        csvEscape(dto.getProduct().getUnitOfMeasure().getName()),
                        csvEscape(dto.getMovementLabel()),
                        csvEscape(dto.getDirection()),
                        dto.getQuantityIn() == null ? "" : dto.getQuantityIn().toPlainString(),
                        dto.getQuantityOut() == null ? "" : dto.getQuantityOut().toPlainString(),
                        dto.getQuantityBefore().toPlainString(),
                        dto.getQuantityAfter().toPlainString(),
                        dto.getUnitCost() == null ? (dto.getCostStatus() == CostStatus.UNKNOWN ? "UNKNOWN" : "") : dto.getUnitCost().toPlainString(),
                        dto.getValueChange() == null ? "" : dto.getValueChange().toPlainString(),
                        dto.getInventoryValueAfter() == null ? "" : dto.getInventoryValueAfter().toPlainString(),
                        csvEscape(dto.getSource() != null && dto.getSource().getInvoiceNumber() != null ? dto.getSource().getInvoiceNumber() : ""),
                        csvEscape(dto.getSource() != null && dto.getSource().getPartyName() != null ? dto.getSource().getPartyName() : ""),
                        csvEscape(dto.getActor() != null ? dto.getActor().getName() : ""),
                        csvEscape(dto.getDescription() == null ? "" : dto.getDescription()),
                        dto.getIsReversal() ? "YES" : "NO"
                ));
            }

            pw.println();
            pw.println("Summary Totals:");
            pw.println("Total Movements," + summary.getMovementCount());
            for (final UnitQuantitySummaryDTO u : summary.getQuantitiesByUnit()) {
                pw.println("Quantity (" + csvEscape(u.getUnitName()) + "),In: " + u.getQuantityIn() + ",Out: " + u.getQuantityOut() + ",Net: " + u.getNetQuantity());
            }
            pw.println("Inventory Value In," + summary.getInventoryValueIn());
            pw.println("Inventory Value Out," + summary.getInventoryValueOut());
            pw.println("Net Inventory Value Change," + summary.getNetInventoryValue());
            if (summary.getUnknownCostMovementCount() > 0) {
                pw.println("WARNING: Unknown cost movements count," + summary.getUnknownCostMovementCount());
            }
        }
        return out.toByteArray();
    }

    private byte[] generatePdf(final Store store, final String fromDateStr, final String toDateStr,
                               final StockMovementFilter filter, final List<StockMovement> movements,
                               final StockMovementSummaryDTO summary) {
        // Plain text wrapped in a clean, self-contained PDF 1.4 stream
        final StringBuilder content = new StringBuilder();
        content.append("Store: ").append(store.getName());
        if (store.getNtn() != null && !store.getNtn().isBlank()) {
            content.append(" (NTN: ").append(store.getNtn()).append(")");
        }
        content.append("\n");
        content.append("Inventory Movement Report: ").append(fromDateStr).append(" to ").append(toDateStr).append("\n\n");
        content.append("Total movements: ").append(summary.getMovementCount()).append("\n");
        for (final UnitQuantitySummaryDTO u : summary.getQuantitiesByUnit()) {
            content.append("  ").append(u.getUnitName()).append(" - In: ").append(u.getQuantityIn())
                    .append(", Out: ").append(u.getQuantityOut()).append(", Net: ").append(u.getNetQuantity()).append("\n");
        }
        content.append("Inventory value change: In Rs ").append(summary.getInventoryValueIn())
                .append(", Out Rs ").append(summary.getInventoryValueOut())
                .append(", Net Rs ").append(summary.getNetInventoryValue()).append("\n");
        if (summary.getUnknownCostMovementCount() > 0) {
            content.append("WARNING: ").append(summary.getUnknownCostMovementCount()).append(" movement(s) with UNKNOWN cost\n");
        }
        content.append("\nMovements:\n");
        content.append(String.format("%-19s | %-20s | %-16s | %-6s | %-8s | %-12s\n",
                "Posting Time", "Product", "Type", "Dir", "Quantity", "Source"));
        content.append("-".repeat(88)).append("\n");

        for (final StockMovement m : movements) {
            final StockMovementListItemDTO dto = mapToListItemDTO(m);
            final String timeStr = dto.getOccurredAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
            final String prodName = truncate(dto.getProduct().getName(), 20);
            final String label = truncate(dto.getMovementLabel(), 16);
            final String qty = dto.getQuantity().toPlainString();
            final String src = truncate(dto.getSource() != null && dto.getSource().getInvoiceNumber() != null
                    ? dto.getSource().getInvoiceNumber() : (dto.getDescription() != null ? dto.getDescription() : "—"), 12);
            content.append(String.format("%-19s | %-20s | %-16s | %-6s | %-8s | %-12s\n",
                    timeStr, prodName, label, dto.getDirection(), qty, src));
        }

        return createSimplePdf(content.toString());
    }

    private static byte[] createSimplePdf(final String text) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final PrintWriter pw = new PrintWriter(out, true, StandardCharsets.US_ASCII);

        final StringBuilder streamContent = new StringBuilder();
        streamContent.append("BT\n/F1 9 Tf\n36 780 Td\n12 TL\n");
        for (final String line : text.split("\n")) {
            final String sanitized = line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
            streamContent.append("(").append(sanitized).append(") '\n");
        }
        streamContent.append("ET\n");

        final byte[] streamBytes = streamContent.toString().getBytes(StandardCharsets.US_ASCII);

        pw.print("%PDF-1.4\n");
        pw.flush();
        final int obj1Offset = out.size();
        pw.print("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        pw.flush();
        final int obj2Offset = out.size();
        pw.print("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");
        pw.flush();
        final int obj3Offset = out.size();
        pw.print("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>\nendobj\n");
        pw.flush();
        final int obj4Offset = out.size();
        pw.print("4 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
        pw.flush();
        out.writeBytes(streamBytes);
        pw.print("endstream\nendobj\n");
        pw.flush();
        final int obj5Offset = out.size();
        pw.print("5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Courier >>\nendobj\n");
        pw.flush();
        final int xrefOffset = out.size();
        pw.print("xref\n0 6\n0000000000 65535 f \n");
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj1Offset));
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj2Offset));
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj3Offset));
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj4Offset));
        pw.print(String.format(Locale.ROOT, "%010d 00000 n \n", obj5Offset));
        pw.print("trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n" + xrefOffset + "\n%%EOF\n");
        pw.flush();

        return out.toByteArray();
    }

    private static String csvEscape(final String val) {
        if (val == null) return "\"\"";
        return "\"" + val.replace("\"", "\"\"") + "\"";
    }

    private static String truncate(final String str, final int max) {
        if (str == null) return "";
        if (str.length() <= max) return str;
        return str.substring(0, max - 1) + "…";
    }

    private static class UnitAccumulator {
        final UUID unitId;
        final String unitName;
        final String unitCode;
        BigDecimal quantityIn = BigDecimal.ZERO;
        BigDecimal quantityOut = BigDecimal.ZERO;

        UnitAccumulator(final UUID unitId, final String unitName, final String unitCode) {
            this.unitId = unitId;
            this.unitName = unitName;
            this.unitCode = unitCode;
        }
    }
}
