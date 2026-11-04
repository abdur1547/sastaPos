package com.sastapos.sasta_pos.product;

import com.sastapos.sasta_pos.bulk.AbstractBulkEntityService;
import com.sastapos.sasta_pos.bulk.BulkColumn;
import com.sastapos.sasta_pos.bulk.BulkResult;
import com.sastapos.sasta_pos.bulk.BulkRow;
import com.sastapos.sasta_pos.bulk.BulkTable;
import com.sastapos.sasta_pos.bulk.BulkWriter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;


/**
 * Bulk writes for the product / tax category links. The row id is the composite key encoded as
 * {@code ["productId","taxCategoryId"]}, which {@link ProductTaxCategory} assigns on insert;
 * links are immutable, so an edit is a delete plus a new link.
 */
@Service
public class ProductTaxCategoryBulkService extends AbstractBulkEntityService {

    static final BulkTable TABLE = BulkTable.scopedBy("product_tax_categories",
            "product_tax_categories.product_id IN (SELECT id FROM products WHERE store_id = CAST(:store_id AS uuid))",
            BulkColumn.uuid("product_id").required().immutable().refersToStoreRow("products"),
            BulkColumn.uuid("tax_category_id").required().immutable()).withTextKey();

    public ProductTaxCategoryBulkService(final BulkWriter writer,
            final PlatformTransactionManager transactionManager) {
        super(TABLE, writer, transactionManager);
    }

    @Override
    public BulkResult upsertAll(final UUID storeId, final List<BulkRow> rows) {
        if (rows.isEmpty()) {
            return new BulkResult();
        }
        final Set<UUID> existingCategories = new HashSet<>(
                writer.jdbc().getJdbcTemplate().queryForList("SELECT id FROM tax_categories", UUID.class));
        final List<BulkRow> valid = new ArrayList<>();
        int skipped = 0;
        for (final BulkRow row : rows) {
            Object catIdObj = row.values().get("tax_category_id");
            if (catIdObj == null && row.id().contains(",")) {
                final String[] parts = row.id().replace("[", "").replace("]", "").replace("\"", "").split(",");
                if (parts.length > 1) {
                    catIdObj = parts[1].trim();
                }
            }
            if (catIdObj != null) {
                try {
                    final UUID catId = UUID.fromString(catIdObj.toString());
                    if (existingCategories.contains(catId)) {
                        valid.add(row);
                        continue;
                    }
                } catch (final IllegalArgumentException ignored) {
                }
            }
            skipped++;
        }
        final BulkResult result = super.upsertAll(storeId, valid);
        result.addApplied(skipped);
        return result;
    }

}
