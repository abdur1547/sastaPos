package com.sastapos.sasta_pos.product;

import com.sastapos.sasta_pos.bulk.AbstractBulkEntityService;
import com.sastapos.sasta_pos.bulk.BulkColumn;
import com.sastapos.sasta_pos.bulk.BulkRejection;
import com.sastapos.sasta_pos.bulk.BulkTable;
import com.sastapos.sasta_pos.bulk.BulkValidationException;
import com.sastapos.sasta_pos.bulk.BulkWriter;
import com.sastapos.sasta_pos.stock_movement.CostStatus;
import com.sastapos.sasta_pos.store.RowStatus;
import com.sastapos.sasta_pos.util.BadRequestException;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;


/**
 * Bulk writes for products. Same rules as {@link ProductService#delete}: a product with sale
 * history is deactivated, never deleted.
 */
@Service
public class ProductBulkService extends AbstractBulkEntityService {

    static final BulkTable TABLE = BulkTable.storeScoped("products",
            BulkColumn.text("name").required(),
            BulkColumn.text("sku"),
            BulkColumn.text("barcode"),
            BulkColumn.text("pct_code").required(),
            BulkColumn.text("description"),
            BulkColumn.numeric("unit_price", 2).required().nonNegative(),
            BulkColumn.numeric("stock_quantity", 2).required().nonNegative().defaultTo(0),
            BulkColumn.numeric("average_cost", 6),
            BulkColumn.numeric("inventory_value", 2),
            BulkColumn.text("cost_status").oneOf(CostStatus.class).defaultTo(CostStatus.UNKNOWN.name()),
            BulkColumn.text("status").required().oneOf(RowStatus.class).defaultTo(RowStatus.ACTIVE.name()),
            BulkColumn.text("tax_basis").oneOf(TaxBasis.class).defaultTo(TaxBasis.TRANSACTION_VALUE.name()),
            BulkColumn.numeric("retail_price", 2),
            BulkColumn.text("tax_classification").oneOf(TaxClassification.class).defaultTo(TaxClassification.STANDARD_RATED.name()),
            BulkColumn.numeric("sales_tax_rate", 4),
            BulkColumn.text("sro_schedule_no"),
            BulkColumn.text("sro_item_serial_no"),
            BulkColumn.bool("fed_applicable").defaultTo(false),
            BulkColumn.numeric("fed_rate", 4).defaultTo(0),
            BulkColumn.text("fed_calculation_type").oneOf(FedCalculationType.class).defaultTo(FedCalculationType.PERCENTAGE_OF_VALUE.name()),
            BulkColumn.uuid("units_of_measure_id").required(),
            BulkColumn.timestamp("date_created").required().immutable().defaultToNow(),
            BulkColumn.timestamp("last_updated").required().defaultToNow());

    public ProductBulkService(final BulkWriter writer, final PlatformTransactionManager transactionManager) {
        super(TABLE, writer, transactionManager);
    }

    @Override
    protected void normalize(final Map<String, Object> values, final boolean insert) {
        if (insert && values.get("cost_status") == null) {
            values.put("cost_status", CostStatus.UNKNOWN.name());
        }
        if (insert) {
            // A new product must carry the fields its sales tax treatment needs (the device form
            // enforces the same rules). Updates only send changed columns, so they are not re-checked.
            final Object raw = values.get("tax_classification");
            final TaxClassification classification = raw == null
                    ? TaxClassification.STANDARD_RATED : TaxClassification.valueOf(raw.toString());
            try {
                SalesTaxTreatment.validate(classification, (BigDecimal) values.get("sales_tax_rate"),
                        (BigDecimal) values.get("retail_price"), (String) values.get("sro_schedule_no"),
                        (String) values.get("sro_item_serial_no"));
            } catch (final BadRequestException e) {
                throw new BulkValidationException(e.getMessage());
            }
            values.put("tax_basis", SalesTaxTreatment.taxBasis(classification).name());
        }
    }

    @Override
    protected List<BulkRejection> applyDelete(final UUID storeId, final List<Object> keys) {
        final var jdbc = writer.jdbc();
        final var params = new MapSqlParameterSource("keys", keys).addValue("storeId", storeId);
        final List<UUID> existing = jdbc.queryForList(
                "SELECT id FROM products WHERE store_id = :storeId AND id IN (:keys)", params, UUID.class);
        if (existing.isEmpty()) {
            return List.of();
        }
        final var existingParams = new MapSqlParameterSource("ids", existing);
        final Set<UUID> sold = new HashSet<>(jdbc.queryForList(
                "SELECT DISTINCT product_id FROM sale_items WHERE product_id IN (:ids)", existingParams, UUID.class));

        if (!sold.isEmpty()) {
            jdbc.update("UPDATE products SET status = 'INACTIVE', last_updated = now() WHERE id IN (:ids)",
                    new MapSqlParameterSource("ids", sold));
        }
        final List<UUID> deletable = existing.stream().filter(id -> !sold.contains(id)).toList();
        if (!deletable.isEmpty()) {
            final var deletableParams = new MapSqlParameterSource("ids", deletable);
            jdbc.update("DELETE FROM stock_movements WHERE product_id IN (:ids)", deletableParams);
            jdbc.update("DELETE FROM product_tax_categories WHERE product_id IN (:ids)", deletableParams);
            writer.delete(TABLE, storeId, deletable);
        }
        return List.of();
    }

}
