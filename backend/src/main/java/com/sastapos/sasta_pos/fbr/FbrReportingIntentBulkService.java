package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.bulk.AbstractBulkEntityService;
import com.sastapos.sasta_pos.bulk.BulkColumn;
import com.sastapos.sasta_pos.bulk.BulkRejection;
import com.sastapos.sasta_pos.bulk.BulkTable;
import com.sastapos.sasta_pos.bulk.BulkValidationException;
import com.sastapos.sasta_pos.bulk.TaxIdColumns;
import com.sastapos.sasta_pos.bulk.BulkWriter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Persists offline fiscal reporting intents and orchestrates mapping to canonical fbr_documents.
 * Implements UC 13 and UC 14b for atomic local-first fiscal outbox capture.
 */
@Service
public class FbrReportingIntentBulkService extends AbstractBulkEntityService {

    private static final BulkTable TABLE = BulkTable.storeScoped("fbr_reporting_intents",
            BulkColumn.text("source_kind").required().oneOf(FbrSourceKind.class),
            BulkColumn.uuid("sale_id").refersToStoreRow("sales"),
            BulkColumn.uuid("purchase_id"),
            BulkColumn.uuid("return_id"),
            BulkColumn.text("origin_terminal_id"),
            BulkColumn.uuid("original_actor_id").refersToStoreRow("users"),
            BulkColumn.uuid("business_operation_id").required(),
            BulkColumn.text("source_snapshot_json").required(),
            BulkColumn.text("source_hash").required(),
            BulkColumn.integer("snapshot_schema_version").defaultTo(1),
            BulkColumn.text("posting_config_json").required(),
            BulkColumn.integer("posting_config_version").defaultTo(1),
            BulkColumn.integer("posting_dispatch_generation").defaultTo(1),
            BulkColumn.text("eligibility_proposal").defaultTo("REPORTABLE"),
            BulkColumn.text("eligibility_reason"),
            BulkColumn.text("environment").defaultTo("SANDBOX").oneOf(Set.of("SANDBOX", "PRODUCTION")),
            BulkColumn.text("taxpayer_identity"),
            BulkColumn.bool("reporting_enabled").defaultTo(false),
            BulkColumn.timestamp("created_at").defaultToNow());

    private final FbrDocumentService fbrDocumentService;
    private final FbrReportingIntentRepository intentRepository;

    public FbrReportingIntentBulkService(
            final BulkWriter writer,
            final PlatformTransactionManager transactionManager,
            final FbrDocumentService fbrDocumentService,
            final FbrReportingIntentRepository intentRepository) {
        super(TABLE, writer, transactionManager);
        this.fbrDocumentService = fbrDocumentService;
        this.intentRepository = intentRepository;
    }

    @Override
    public com.sastapos.sasta_pos.bulk.BulkResult upsertAll(final UUID storeId, final List<com.sastapos.sasta_pos.bulk.BulkRow> rows) {
        final com.sastapos.sasta_pos.bulk.BulkResult result = new com.sastapos.sasta_pos.bulk.BulkResult();
        final java.util.List<com.sastapos.sasta_pos.bulk.BulkRow> validRows = new java.util.ArrayList<>(rows.size());
        for (final com.sastapos.sasta_pos.bulk.BulkRow row : rows) {
            try {
                final UUID intentId = UUID.fromString(row.id().trim());
                final java.util.Optional<FbrReportingIntent> existing = intentRepository.findByIdAndStoreId(intentId, storeId);
                if (existing.isPresent()) {
                    final String existingHash = existing.get().getSourceHash();
                    final Object incomingHash = row.values().get("source_hash");
                    if (incomingHash != null && !existingHash.equals(incomingHash.toString().trim())) {
                        result.reject(row.id(), "Conflicting intent payload for intent ID " + row.id());
                        continue;
                    }
                }
                validRows.add(row);
            } catch (final Exception e) {
                validRows.add(row);
            }
        }
        if (!validRows.isEmpty()) {
            result.merge(super.upsertAll(storeId, validRows));
        }
        return result;
    }

    @Override
    protected void normalize(final Map<String, Object> values, final boolean insert) {
        TaxIdColumns.ntn(values, "taxpayer_identity");
        if (!insert) {
            return;
        }
        final String sourceKind = (String) values.get("source_kind");
        if (sourceKind == null || sourceKind.isBlank()) {
            throw new BulkValidationException("source_kind is required");
        }
        if (FbrSourceKind.SALE.name().equals(sourceKind) && values.get("sale_id") == null) {
            throw new BulkValidationException("sale_id is required for SALE reporting intent");
        }
        final String sourceHash = (String) values.get("source_hash");
        if (sourceHash == null || sourceHash.isBlank() || sourceHash.length() != 64) {
            throw new BulkValidationException("source_hash must be a valid 64-character SHA-256 hex string");
        }
    }

    @Override
    protected void afterWrite(final UUID storeId, final List<BulkWriter.TypedRow> rows, final List<Object> refused) {
        for (final BulkWriter.TypedRow row : rows) {
            if (!refused.contains(row.key())) {
                final UUID intentId = (UUID) row.key();
                fbrDocumentService.processIntent(storeId, intentId, row.values());
            }
        }
    }

    @Override
    protected List<BulkRejection> applyDelete(final UUID storeId, final List<Object> keys) {
        return keys.stream().map(key -> new BulkRejection(key.toString(), "fiscal reporting intents cannot be deleted")).toList();
    }

}
