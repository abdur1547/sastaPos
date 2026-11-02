-- V18__tax_ledger_statutory_columns.sql
-- Add statutory reporting snapshot columns and performance index to tax_ledgers

ALTER TABLE tax_ledgers ADD COLUMN IF NOT EXISTS pct_code VARCHAR(50);
ALTER TABLE tax_ledgers ADD COLUMN IF NOT EXISTS party_province VARCHAR(10);
ALTER TABLE tax_ledgers ADD COLUMN IF NOT EXISTS buyer_type VARCHAR(50);
ALTER TABLE tax_ledgers ADD COLUMN IF NOT EXISTS sale_type VARCHAR(50);

CREATE INDEX IF NOT EXISTS idx_tax_ledgers_store_period_dir ON tax_ledgers (store_id, tax_period, direction);

