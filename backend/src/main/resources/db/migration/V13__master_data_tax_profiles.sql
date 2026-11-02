-- V13: Master Data Tax Profiles & Validations
-- Aligns database columns and defaults for stores, products, customers, and vendors with statutory Phase 2 contracts.

-- 1. Customers: ensure address column exists and defaults align
ALTER TABLE customers ADD COLUMN IF NOT EXISTS address text;
ALTER TABLE customers ALTER COLUMN sales_tax_registration_status SET DEFAULT 'UNREGISTERED';
ALTER TABLE customers ALTER COLUMN buyer_type SET DEFAULT 'BUSINESS';
ALTER TABLE customers ALTER COLUMN atl_status SET DEFAULT 'ACTIVE';
ALTER TABLE customers ALTER COLUMN province_code SET DEFAULT 'PB';
ALTER TABLE customers ALTER COLUMN is_withholding_agent SET DEFAULT false;

-- 2. Stores: align defaults
ALTER TABLE stores ALTER COLUMN sales_tax_registration_status SET DEFAULT 'UNREGISTERED';
ALTER TABLE stores ALTER COLUMN taxpayer_category SET DEFAULT 'INDIVIDUAL';
ALTER TABLE stores ALTER COLUMN seller_province_code SET DEFAULT 'PB';
ALTER TABLE stores ALTER COLUMN is_withholding_agent SET DEFAULT false;

-- 3. Vendors: align defaults
ALTER TABLE vendors ALTER COLUMN sales_tax_registration_status SET DEFAULT 'UNREGISTERED';
ALTER TABLE vendors ALTER COLUMN vendor_type SET DEFAULT 'DISTRIBUTOR';
ALTER TABLE vendors ALTER COLUMN atl_status SET DEFAULT 'ACTIVE';
ALTER TABLE vendors ALTER COLUMN province_code SET DEFAULT 'PB';
ALTER TABLE vendors ALTER COLUMN is_withholding_agent SET DEFAULT false;

-- 4. Products: align defaults
ALTER TABLE products ALTER COLUMN tax_basis SET DEFAULT 'TRANSACTION_VALUE';
ALTER TABLE products ALTER COLUMN tax_classification SET DEFAULT 'STANDARD_RATED';
ALTER TABLE products ALTER COLUMN fed_applicable SET DEFAULT false;
ALTER TABLE products ALTER COLUMN fed_rate SET DEFAULT 0.0000;
ALTER TABLE products ALTER COLUMN fed_calculation_type SET DEFAULT 'PERCENTAGE_OF_VALUE';

-- 5. Indexes for fast statutory lookups
CREATE INDEX IF NOT EXISTS idx_customers_strn ON customers (strn);
CREATE INDEX IF NOT EXISTS idx_customers_cnic ON customers (cnic);
CREATE INDEX IF NOT EXISTS idx_vendors_strn ON vendors (strn);
CREATE INDEX IF NOT EXISTS idx_stores_strn ON stores (strn);
CREATE INDEX IF NOT EXISTS idx_products_tax_basis ON products (tax_basis);

