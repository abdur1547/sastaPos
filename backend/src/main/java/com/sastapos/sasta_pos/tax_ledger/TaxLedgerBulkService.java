package com.sastapos.sasta_pos.tax_ledger;

import com.sastapos.sasta_pos.bulk.AbstractBulkEntityService;
import com.sastapos.sasta_pos.bulk.BulkColumn;
import com.sastapos.sasta_pos.bulk.BulkTable;
import com.sastapos.sasta_pos.bulk.BulkWriter;
import com.sastapos.sasta_pos.bulk.TaxIdColumns;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

@Service
public class TaxLedgerBulkService extends AbstractBulkEntityService {

    private static final BulkTable TABLE = BulkTable.storeScoped("tax_ledgers",
            BulkColumn.text("tax_period").required(),
            BulkColumn.text("transaction_type").required().oneOf(TaxLedgerTransactionType.class),
            BulkColumn.text("direction").required().oneOf(TaxLedgerDirection.class),
            BulkColumn.uuid("document_id").required(),
            BulkColumn.uuid("document_item_id"),
            BulkColumn.text("invoice_number").required(),
            BulkColumn.text("party_type").required().oneOf(PartyType.class),
            BulkColumn.uuid("party_id"),
            BulkColumn.text("party_name"),
            BulkColumn.text("party_ntn"),
            BulkColumn.text("party_strn"),
            BulkColumn.text("party_cnic"),
            BulkColumn.text("party_registration_status").required().oneOf(TaxRegistrationStatus.class),
            BulkColumn.text("tax_type").required(),
            BulkColumn.numeric("tax_rate", 4).required(),
            BulkColumn.numeric("taxable_base", 2).required(),
            BulkColumn.numeric("tax_amount", 2).required(),
            BulkColumn.bool("is_recoverable").defaultTo(true),
            BulkColumn.bool("is_inadmissible").defaultTo(false),
            BulkColumn.text("inadmissible_reason"),
            BulkColumn.uuid("reversal_of_tax_entry_id"),
            BulkColumn.text("pct_code"),
            BulkColumn.text("party_province"),
            BulkColumn.text("buyer_type"),
            BulkColumn.text("sale_type"),
            BulkColumn.timestamp("occurred_at").required().defaultToNow(),
            BulkColumn.timestamp("date_created").defaultToNow(),
            BulkColumn.timestamp("last_updated").defaultToNow());

    public TaxLedgerBulkService(final BulkWriter writer, final PlatformTransactionManager transactionManager) {
        super(TABLE, writer, transactionManager);
    }

    @Override
    protected void normalize(final Map<String, Object> values, final boolean insert) {
        TaxIdColumns.ntn(values, "party_ntn");
        TaxIdColumns.strn(values, "party_strn");
        TaxIdColumns.cnic(values, "party_cnic");
    }
}

