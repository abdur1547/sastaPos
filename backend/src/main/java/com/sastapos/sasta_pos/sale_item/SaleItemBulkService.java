package com.sastapos.sasta_pos.sale_item;

import com.sastapos.sasta_pos.bulk.AbstractBulkEntityService;
import com.sastapos.sasta_pos.bulk.BulkColumn;
import com.sastapos.sasta_pos.bulk.BulkTable;
import com.sastapos.sasta_pos.bulk.BulkValidationException;
import com.sastapos.sasta_pos.bulk.BulkWriter;
import com.sastapos.sasta_pos.product.TaxBasis;
import com.sastapos.sasta_pos.product.TaxClassification;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;


@Service
public class SaleItemBulkService extends AbstractBulkEntityService {

    private static final BulkTable TABLE = BulkTable.scopedBy("sale_items",
            "sale_items.sale_id IN (SELECT id FROM sales WHERE store_id = CAST(:store_id AS uuid))",
            BulkColumn.text("product_name").required(),
            BulkColumn.text("sku"),
            BulkColumn.text("pct_code"),
            BulkColumn.text("uo_m"),
            BulkColumn.numeric("fbr_quantity", 4),
            BulkColumn.numeric("quantity", 2).required().nonNegative(),
            BulkColumn.numeric("unit_price", 2).required().nonNegative(),
            BulkColumn.text("tax_mode").defaultTo("INCLUSIVE"),
            BulkColumn.text("tax_basis").oneOf(TaxBasis.class).defaultTo(TaxBasis.TRANSACTION_VALUE.name()),
            BulkColumn.numeric("retail_price", 2),
            BulkColumn.numeric("tax_base", 2),
            BulkColumn.numeric("discount_amount", 2).defaultTo(0),
            BulkColumn.numeric("tax_rate", 4).required().nonNegative(),
            BulkColumn.numeric("taxable_amount", 2).required().nonNegative(),
            BulkColumn.numeric("sales_tax_rate", 4).defaultTo(0),
            BulkColumn.numeric("sales_tax_amount", 2).defaultTo(0),
            BulkColumn.numeric("further_tax_rate", 4).defaultTo(0),
            BulkColumn.numeric("further_tax_amount", 2).defaultTo(0),
            BulkColumn.numeric("extra_tax_rate", 4).defaultTo(0),
            BulkColumn.numeric("extra_tax_amount", 2).defaultTo(0),
            BulkColumn.numeric("fed_rate", 4).defaultTo(0),
            BulkColumn.numeric("fed_amount", 2).defaultTo(0),
            BulkColumn.numeric("sales_tax_withheld_rate", 4).defaultTo(0),
            BulkColumn.numeric("sales_tax_withheld_amount", 2).defaultTo(0),
            BulkColumn.numeric("income_tax_withheld_rate", 4).defaultTo(0),
            BulkColumn.numeric("income_tax_withheld_amount", 2).defaultTo(0),
            BulkColumn.numeric("total_tax_amount", 2).defaultTo(0),
            BulkColumn.numeric("line_total", 2).required().nonNegative(),
            BulkColumn.text("tax_classification").oneOf(TaxClassification.class).defaultTo(TaxClassification.STANDARD_RATED.name()),
            BulkColumn.text("sro_schedule_no"),
            BulkColumn.text("sro_item_serial_no"),
            BulkColumn.text("tax_details"),
            BulkColumn.uuid("sale_id").required().immutable().refersToStoreRow("sales"),
            BulkColumn.uuid("product_id").required().immutable().refersToStoreRow("products"),
            BulkColumn.timestamp("date_created").required().immutable().defaultToNow(),
            BulkColumn.timestamp("last_updated").required().defaultToNow());

    public SaleItemBulkService(final BulkWriter writer, final PlatformTransactionManager transactionManager) {
        super(TABLE, writer, transactionManager);
    }

    @Override
    protected void normalize(final Map<String, Object> values, final boolean insert) {
        if (values.containsKey("quantity") && ((BigDecimal) values.get("quantity")).signum() <= 0) {
            throw new BulkValidationException("quantity must be > 0");
        }
        if (insert) {
            if (values.get("tax_base") == null && values.get("taxable_amount") != null) {
                values.put("tax_base", values.get("taxable_amount"));
            }
            if (values.get("sales_tax_rate") == null && values.get("tax_rate") != null) {
                values.put("sales_tax_rate", values.get("tax_rate"));
            }
            if (values.get("sales_tax_amount") == null && values.get("line_total") != null && values.get("taxable_amount") != null) {
                final BigDecimal lineTotal = (BigDecimal) values.get("line_total");
                final BigDecimal taxableAmount = (BigDecimal) values.get("taxable_amount");
                values.put("sales_tax_amount", lineTotal.subtract(taxableAmount));
            }
            if (values.get("total_tax_amount") == null && values.get("sales_tax_amount") != null) {
                values.put("total_tax_amount", values.get("sales_tax_amount"));
            }
        }
    }
}
