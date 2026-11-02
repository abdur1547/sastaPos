-- V14: Sale items and sales tax breakdown snapshots for Pakistan Wholesale Tax Engine.

-- 1. Sales: Tax registration snapshots and net payable
ALTER TABLE sales ADD COLUMN IF NOT EXISTS customer_registration_status_snapshot varchar(50) NOT NULL DEFAULT 'UNREGISTERED';
ALTER TABLE sales ADD COLUMN IF NOT EXISTS customer_strn_snapshot varchar(255);
ALTER TABLE sales ADD COLUMN IF NOT EXISTS customer_ntn_cnic_snapshot varchar(255);
ALTER TABLE sales ADD COLUMN IF NOT EXISTS store_registration_status_snapshot varchar(50) NOT NULL DEFAULT 'UNREGISTERED';
ALTER TABLE sales ADD COLUMN IF NOT EXISTS store_strn_snapshot varchar(255);

UPDATE sales SET net_payable_amount = total_amount WHERE net_payable_amount IS NULL;
ALTER TABLE sales ALTER COLUMN net_payable_amount SET DEFAULT 0.00;

-- 2. Sale Items: Statutory tax breakdown snapshots
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS pct_code varchar(50);
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS uo_m varchar(100);
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS tax_mode varchar(50) NOT NULL DEFAULT 'EXCLUSIVE';
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS tax_basis varchar(50) NOT NULL DEFAULT 'TRANSACTION_VALUE';
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS retail_price numeric(18,2);
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS tax_base numeric(18,2);
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS discount_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS sales_tax_rate numeric(18,4) NOT NULL DEFAULT 0.0000;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS sales_tax_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS sales_tax_withheld_rate numeric(18,4) NOT NULL DEFAULT 0.0000;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS income_tax_withheld_rate numeric(18,4) NOT NULL DEFAULT 0.0000;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS total_tax_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS tax_classification varchar(50) NOT NULL DEFAULT 'STANDARD_RATED';
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS sro_schedule_no varchar(100);
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS tax_details text;

-- 3. Backfill existing sale items
UPDATE sale_items SET tax_base = taxable_amount WHERE tax_base IS NULL;
UPDATE sale_items SET sales_tax_rate = tax_rate WHERE sales_tax_rate = 0.0000 AND tax_rate > 0;
UPDATE sale_items SET sales_tax_amount = round((tax_rate * taxable_amount)::numeric, 2) WHERE sales_tax_amount = 0.00 AND tax_rate > 0;
UPDATE sale_items SET total_tax_amount = sales_tax_amount WHERE total_tax_amount = 0.00 AND sales_tax_amount > 0;

