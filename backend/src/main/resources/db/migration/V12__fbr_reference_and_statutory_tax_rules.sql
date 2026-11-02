-- V12: FBR Digital Invoicing Reference Data, Versioned Statutory Tax Rules, and Tax Ledgers.
-- Complies with Pakistan Sales Tax Act 1990, Sales Tax Rules 2006, and PRAL Digital Invoicing v1.12.

-- 1. Versioned Statutory Tax Rules
CREATE TABLE IF NOT EXISTS tax_rules (
    id UUID PRIMARY KEY,
    code VARCHAR(100) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    tax_type VARCHAR(50) NOT NULL,
    rate NUMERIC(18,4) NOT NULL,
    calculation_basis VARCHAR(50) NOT NULL DEFAULT 'VALUE',
    applies_to_unregistered_only BOOLEAN NOT NULL DEFAULT FALSE,
    applies_to_withholding_agents_only BOOLEAN NOT NULL DEFAULT FALSE,
    taxpayer_category VARCHAR(50) NOT NULL DEFAULT 'ALL',
    effective_from DATE NOT NULL,
    effective_to DATE,
    sro_reference VARCHAR(255),
    jurisdiction VARCHAR(50) NOT NULL DEFAULT 'FEDERAL_FBR',
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    date_created TIMESTAMPTZ NOT NULL,
    last_updated TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_tax_rules_code ON tax_rules (code);
CREATE INDEX IF NOT EXISTS idx_tax_rules_effective ON tax_rules (effective_from, effective_to);

-- 2. Units of Measure: Statutory FBR & Wholesale Packaging Extensions
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS fbr_uom_code varchar(20);
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS fbr_uom_description varchar(100);
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS is_fbr_standard boolean NOT NULL DEFAULT true;
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS base_unit_id uuid REFERENCES units_of_measures(id);
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS conversion_factor numeric(18,6) NOT NULL DEFAULT 1.000000;

CREATE INDEX IF NOT EXISTS idx_uom_fbr_code ON units_of_measures (fbr_uom_code);
CREATE INDEX IF NOT EXISTS idx_uom_base_unit ON units_of_measures (base_unit_id);

-- 3. Stores: Pakistan Tax Registration Profile
ALTER TABLE stores ADD COLUMN IF NOT EXISTS strn varchar(255);
ALTER TABLE stores ADD COLUMN IF NOT EXISTS sales_tax_registration_status varchar(50) NOT NULL DEFAULT 'REGISTERED';
ALTER TABLE stores ADD COLUMN IF NOT EXISTS taxpayer_category varchar(50) NOT NULL DEFAULT 'COMPANY';
ALTER TABLE stores ADD COLUMN IF NOT EXISTS seller_province_code varchar(10) NOT NULL DEFAULT 'PB';
ALTER TABLE stores ADD COLUMN IF NOT EXISTS is_withholding_agent boolean NOT NULL DEFAULT false;

-- 4. Products: Pakistan Wholesale Tax Engine Fields
ALTER TABLE products ADD COLUMN IF NOT EXISTS tax_basis varchar(50) NOT NULL DEFAULT 'TRANSACTION_VALUE';
ALTER TABLE products ADD COLUMN IF NOT EXISTS retail_price numeric(18,2);
ALTER TABLE products ADD COLUMN IF NOT EXISTS tax_classification varchar(50) NOT NULL DEFAULT 'STANDARD_RATED';
ALTER TABLE products ADD COLUMN IF NOT EXISTS sro_schedule_no varchar(100);
ALTER TABLE products ADD COLUMN IF NOT EXISTS fed_applicable boolean NOT NULL DEFAULT false;
ALTER TABLE products ADD COLUMN IF NOT EXISTS fed_rate numeric(18,4) NOT NULL DEFAULT 0.0000;
ALTER TABLE products ADD COLUMN IF NOT EXISTS fed_calculation_type varchar(50) NOT NULL DEFAULT 'PERCENTAGE';

-- 5. Customers: Taxpayer Profile & Registration Status
ALTER TABLE customers ADD COLUMN IF NOT EXISTS strn varchar(255);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS sales_tax_registration_status varchar(50) NOT NULL DEFAULT 'UNREGISTERED';
ALTER TABLE customers ADD COLUMN IF NOT EXISTS cnic varchar(50);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS buyer_type varchar(50) NOT NULL DEFAULT 'INDIVIDUAL';
ALTER TABLE customers ADD COLUMN IF NOT EXISTS is_withholding_agent boolean NOT NULL DEFAULT false;
ALTER TABLE customers ADD COLUMN IF NOT EXISTS atl_status varchar(20) NOT NULL DEFAULT 'INACTIVE';
ALTER TABLE customers ADD COLUMN IF NOT EXISTS province_code varchar(10) NOT NULL DEFAULT 'PB';

-- 6. Vendors: Tax Jurisdiction and Withholding Flags
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS vendor_type varchar(50) NOT NULL DEFAULT 'WHOLESALER';
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS is_withholding_agent boolean NOT NULL DEFAULT false;
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS atl_status varchar(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS province_code varchar(10) NOT NULL DEFAULT 'PB';

-- 7. Sales and Sale Items: Component-wise Tax Breakdowns
ALTER TABLE sales ADD COLUMN IF NOT EXISTS further_tax_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sales ADD COLUMN IF NOT EXISTS extra_tax_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sales ADD COLUMN IF NOT EXISTS fed_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sales ADD COLUMN IF NOT EXISTS sales_tax_withheld_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sales ADD COLUMN IF NOT EXISTS income_tax_withheld_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sales ADD COLUMN IF NOT EXISTS net_payable_amount numeric(18,2);
ALTER TABLE sales ADD COLUMN IF NOT EXISTS tax_pricing_mode varchar(50) NOT NULL DEFAULT 'TAX_EXCLUSIVE';

ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS further_tax_rate numeric(18,4) NOT NULL DEFAULT 0.0000;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS further_tax_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS extra_tax_rate numeric(18,4) NOT NULL DEFAULT 0.0000;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS extra_tax_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS fed_rate numeric(18,4) NOT NULL DEFAULT 0.0000;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS fed_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS sales_tax_withheld_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS income_tax_withheld_amount numeric(18,2) NOT NULL DEFAULT 0.00;
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS retail_price_snapshot numeric(18,2);
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS uom_snapshot varchar(100);
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS fbr_quantity numeric(18,4);

-- 8. Tax Ledgers: Append-only Tax Audit Subledger (Annexure C, Annexure A, Monthly Return Reconciliation)
CREATE TABLE IF NOT EXISTS tax_ledgers (
    id UUID PRIMARY KEY,
    store_id UUID NOT NULL REFERENCES stores (id),
    tax_period VARCHAR(7) NOT NULL,
    transaction_type VARCHAR(50) NOT NULL,
    direction VARCHAR(20) NOT NULL,
    document_id UUID NOT NULL,
    document_item_id UUID,
    invoice_number VARCHAR(255) NOT NULL,
    party_type VARCHAR(50) NOT NULL,
    party_id UUID,
    party_name VARCHAR(255),
    party_ntn VARCHAR(50),
    party_strn VARCHAR(50),
    party_cnic VARCHAR(50),
    party_registration_status VARCHAR(50) NOT NULL,
    tax_type VARCHAR(50) NOT NULL,
    tax_rate NUMERIC(18,4) NOT NULL,
    taxable_base NUMERIC(18,2) NOT NULL,
    tax_amount NUMERIC(18,2) NOT NULL,
    is_recoverable BOOLEAN NOT NULL DEFAULT TRUE,
    is_inadmissible BOOLEAN NOT NULL DEFAULT FALSE,
    inadmissible_reason TEXT,
    reversal_of_tax_entry_id UUID REFERENCES tax_ledgers (id),
    occurred_at TIMESTAMPTZ NOT NULL,
    date_created TIMESTAMPTZ NOT NULL,
    last_updated TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_tax_ledgers_period ON tax_ledgers (store_id, tax_period, tax_type, direction);
CREATE INDEX IF NOT EXISTS idx_tax_ledgers_document ON tax_ledgers (document_id);
CREATE INDEX IF NOT EXISTS idx_tax_ledgers_party ON tax_ledgers (party_id, party_type);

-- 9. Seed Statutory Global Tax Categories
INSERT INTO tax_categories (id, name, code, rate, calculation_type, is_exempt, is_active, store_id, date_created, last_updated)
SELECT gen_random_uuid(), s.name, s.code, s.rate, 'PERCENTAGE', s.is_exempt, true, NULL, now(), now()
FROM (VALUES
    ('Standard Sales Tax (GST 18%)',        'GST18',          18.0, false),
    ('Third Schedule MRP Goods (18%)',      'THIRD_SCHED',   18.0, false),
    ('Reduced Sales Tax (8th Sched 10%)',   'EIGHTH_SCHED_10',10.0, false),
    ('Reduced Sales Tax (8th Sched 1%)',    'EIGHTH_SCHED_1',  1.0, false),
    ('Zero Rated (5th Schedule)',           'ZERO_RATED',      0.0, false),
    ('Exempt (6th Schedule)',               'EXEMPT',          0.0, true),
    ('Further Tax (4%)',                    'FURTHER4',        4.0, false),
    ('FED Carbonated Beverages (20%)',      'FED_BEV_20',     20.0, false),
    ('FED Juices and Syrups (20%)',         'FED_JUICE_20',   20.0, false),
    ('Punjab Sales Tax on Services (16%)',  'PRA_SERVICES_16',16.0, false),
    ('Sindh Sales Tax on Services (15%)',   'SRB_SERVICES_15',15.0, false),
    ('KP Sales Tax on Services (15%)',      'KPRA_SERVICES_15',15.0, false),
    ('Balochistan Sales Tax (15%)',         'BRA_SERVICES_15', 15.0, false),
    ('Islamabad Sales Tax on Services (16%)','ICT_SERVICES_16',16.0, false)
) AS s (name, code, rate, is_exempt)
ON CONFLICT (code) DO NOTHING;

-- 10. Seed Statutory Tax Rules
INSERT INTO tax_rules (
    id, code, name, tax_type, rate, calculation_basis,
    applies_to_unregistered_only, applies_to_withholding_agents_only,
    taxpayer_category, effective_from, effective_to, sro_reference,
    jurisdiction, is_default, date_created, last_updated
)
SELECT gen_random_uuid(), s.code, s.name, s.tax_type, s.rate, s.basis,
       s.unreg_only, s.wht_only, s.category, s.eff_from::date, NULL, s.sro,
       s.jurisdiction, s.is_default, now(), now()
FROM (VALUES
    ('GST_STD_18',
     'Standard Sales Tax (18%)',
     'SALES_TAX',
     18.0000, 'VALUE', false, false, 'ALL', '2023-02-14',
     'Sales Tax Act 1990 s. 3(1)', 'FEDERAL_FBR', true),

    ('FURTHER_TAX_4',
     'Further Tax on Unregistered Supplies (4%)',
     'FURTHER_TAX',
     4.0000, 'VALUE', true, false, 'ALL', '2023-07-01',
     'Sales Tax Act 1990 s. 3(1A)', 'FEDERAL_FBR', false),

    ('ST_WHT_11TH_SCHED',
     'Sales Tax Withholding (1/5th)',
     'SALES_TAX_WITHHOLDING',
     3.6000, 'VALUE', false, true, 'ALL', '2020-07-01',
     '11th Schedule to Sales Tax Act 1990', 'FEDERAL_FBR', false),

    ('WHT_SEC153_CO_ATL',
     'WHT Goods Supply to Corporate Filer (5%)',
     'INCOME_TAX_WITHHOLDING',
     5.0000, 'VALUE', false, true, 'COMPANY', '2024-07-01',
     'Income Tax Ordinance 2001 s. 153(1)(a)', 'FEDERAL_FBR', false),

    ('WHT_SEC153_CO_NON_ATL',
     'WHT Goods Supply to Corporate Non-ATL (10%)',
     'INCOME_TAX_WITHHOLDING',
     10.0000, 'VALUE', false, true, 'COMPANY', '2024-07-01',
     'ITO 2001 s. 153 read with 10th Schedule', 'FEDERAL_FBR', false),

    ('WHT_SEC153_IND_ATL',
     'WHT Goods Supply to Individual/AOP Filer (5.5%)',
     'INCOME_TAX_WITHHOLDING',
     5.5000, 'VALUE', false, true, 'INDIVIDUAL', '2024-07-01',
     'Income Tax Ordinance 2001 s. 153(1)(a)', 'FEDERAL_FBR', false),

    ('WHT_SEC153_IND_NON_ATL',
     'WHT Goods Supply to Individual/AOP Non-ATL (11%)',
     'INCOME_TAX_WITHHOLDING',
     11.0000, 'VALUE', false, true, 'INDIVIDUAL', '2024-07-01',
     'ITO 2001 s. 153 read with 10th Schedule', 'FEDERAL_FBR', false),

    ('WHT_SEC153_FMCG_DIST',
     'WHT FMCG Wholesale Concession (2%)',
     'INCOME_TAX_WITHHOLDING',
     2.0000, 'VALUE', false, true, 'ALL', '2024-07-01',
     'ITO 2001 2nd Sched Part II Cl 24B', 'FEDERAL_FBR', false)
) AS s (code, name, tax_type, rate, basis, unreg_only, wht_only, category, eff_from, sro, jurisdiction, is_default)
ON CONFLICT (code) DO NOTHING;

