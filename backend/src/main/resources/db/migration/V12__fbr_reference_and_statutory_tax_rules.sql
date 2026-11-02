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

-- Seed 30 Statutory FBR Base Units (PRAL Technical Specification Section 4.3)
INSERT INTO units_of_measures (id, name, code, allows_fraction, is_active, fbr_uom_code, fbr_uom_description, is_fbr_standard, conversion_factor, date_created, last_updated)
SELECT gen_random_uuid(), s.name, s.code, s.allows_fraction, true, s.fbr_code, s.fbr_desc, true, 1.000000, now(), now()
FROM (VALUES
    ('Pieces',          'pcs',     false, 'U1000069', 'Pieces'),
    ('Kilogram',        'kg',      true,  'U1000013', 'KG'),
    ('Gram',            'g',       true,  'U1000059', 'Gram'),
    ('Liter',           'l',       true,  'U1000009', 'Liter'),
    ('Maund (40KG)',    '40kg',    true,  'U1000008', '40KG'),
    ('Bag',             'bag',     true,  'U1000012', 'Bag'),
    ('Packs',           'pack',    false, 'U1000071', 'Packs'),
    ('Dozen',           'dz',      false, 'U1000057', 'Dozen'),
    ('Metric Ton',      'mt',      true,  'U1000003', 'MT'),
    ('Meter',           'm',       true,  'U1000048', 'Meter'),
    ('Pair',            'pair',    false, 'U1000073', 'Pair'),
    ('Set',             'set',     false, 'U1000005', 'SET'),
    ('Square Yard',     'sq_yd',   true,  'U1000011', 'Sq Yard'),
    ('Kilowatt Hour',   'kwh',     true,  'U1000006', 'KWH'),
    ('MMBTU',           'mmbtu',   true,  'U1000046', 'MMBTU'),
    ('Carat',           'carat',   true,  'U1000053', 'Carat'),
    ('Cubic Metre',     'm3',      true,  'U1000055', 'Cubic Metre'),
    ('Gallon',          'gal',     true,  'U1000061', 'Gallon'),
    ('Kilogram (Alt)',  'alt_kg',  true,  'U1000063', 'Kilogram'),
    ('Pound',           'lb',      true,  'U1000065', 'Pound'),
    ('Timber Logs',     'log',     false, 'U1000067', 'Timber Logs'),
    ('Square Foot',     'sq_ft',   true,  'U1000075', 'Square Foot'),
    ('Square Metre',    'sq_m',    true,  'U1000077', 'Square Metre'),
    ('Thousand Unit',   'k_unit',  false, 'U1000079', 'Thousand Unit'),
    ('Mega Watt',       'mw',      true,  'U1000081', 'Mega Watt'),
    ('Foot',            'ft',      true,  'U1000083', 'Foot'),
    ('Barrels',         'bbl',     true,  'U1000085', 'Barrels'),
    ('Number',          'num',     false, 'U1000087', 'Number'),
    ('Bill of Lading',  'bl',      false, 'U1000004', 'Bill of lading'),
    ('Others',          'other',   true,  'U1000088', 'Others')
) AS s (name, code, allows_fraction, fbr_code, fbr_desc)
ON CONFLICT (code) DO UPDATE
SET fbr_uom_code = EXCLUDED.fbr_uom_code,
    fbr_uom_description = EXCLUDED.fbr_uom_description,
    is_fbr_standard = true,
    conversion_factor = 1.000000,
    allows_fraction = EXCLUDED.allows_fraction,
    last_updated = now();

-- Preserved legacy dev unit aliases (supporting existing migrations & seed products)
INSERT INTO units_of_measures (id, name, code, allows_fraction, is_active, fbr_uom_code, fbr_uom_description, is_fbr_standard, conversion_factor, date_created, last_updated)
SELECT gen_random_uuid(), s.name, s.code, s.allows_fraction, true, s.fbr_code, s.fbr_desc, false, s.conv, now(), now()
FROM (VALUES
    ('Milliliter',      'ml',     true,  'U1000009', 'Liter',   0.001000),
    ('Centimeter',      'cm',     true,  'U1000048', 'Meter',   0.010000),
    ('Box',             'box',    false, 'U1000069', 'Pieces',  1.000000),
    ('Carton',          'ctn',    false, 'U1000069', 'Pieces',  12.000000),
    ('Bottle',          'btl',    false, 'U1000069', 'Pieces',  1.000000),
    ('Roll',            'roll',   false, 'U1000069', 'Pieces',  1.000000),
    ('Sachet',          'sachet', false, 'U1000069', 'Pieces',  1.000000),
    ('Can',             'can',    false, 'U1000069', 'Pieces',  1.000000),
    ('Packet',          'pkt',    false, 'U1000071', 'Packs',   1.000000),
    ('Ton',             'ton',    true,  'U1000003', 'MT',      1.000000)
) AS s (name, code, allows_fraction, fbr_code, fbr_desc, conv)
ON CONFLICT (code) DO UPDATE
SET is_fbr_standard = false,
    fbr_uom_code = EXCLUDED.fbr_uom_code,
    fbr_uom_description = EXCLUDED.fbr_uom_description,
    conversion_factor = EXCLUDED.conversion_factor,
    last_updated = now();

-- Commercial Wholesale Packaging Units (convert automatically to FBR base units)
INSERT INTO units_of_measures (id, name, code, allows_fraction, is_active, fbr_uom_code, fbr_uom_description, is_fbr_standard, conversion_factor, date_created, last_updated)
SELECT gen_random_uuid(), s.name, s.code, false, true, s.fbr_code, s.fbr_desc, false, s.conv, now(), now()
FROM (VALUES
    ('Carton of 24',      'ctn-24',   'U1000069', 'Pieces',  24.000000),
    ('Carton of 12',      'ctn-12',   'U1000069', 'Pieces',  12.000000),
    ('Carton of 48',      'ctn-48',   'U1000069', 'Pieces',  48.000000),
    ('Carton of 36',      'ctn-36',   'U1000069', 'Pieces',  36.000000),
    ('Ghee/Oil Tin 16L',  'tin-16l',  'U1000009', 'Liter',   16.000000),
    ('Cooking Oil Tin 5L','tin-5l',   'U1000009', 'Liter',   5.000000),
    ('Sugar/Grain Bag 50KG','bag-50kg','U1000013','KG',      50.000000),
    ('Atta Bag 20KG',     'bag-20kg', 'U1000013', 'KG',      20.000000),
    ('Atta Bag 10KG',     'bag-10kg', 'U1000013', 'KG',      10.000000),
    ('Crate of 24',       'crate-24', 'U1000069', 'Pieces',  24.000000),
    ('Box of 6 Packs',    'box-6',    'U1000071', 'Packs',   6.000000)
) AS s (name, code, fbr_code, fbr_desc, conv)
ON CONFLICT (code) DO UPDATE
SET conversion_factor = EXCLUDED.conversion_factor,
    fbr_uom_code = EXCLUDED.fbr_uom_code,
    fbr_uom_description = EXCLUDED.fbr_uom_description,
    last_updated = now();

-- Wire base_unit_id FK for all packaging units
UPDATE units_of_measures u
SET base_unit_id = b.id
FROM units_of_measures b
WHERE u.base_unit_id IS NULL
  AND u.fbr_uom_code = b.fbr_uom_code
  AND b.is_fbr_standard = true
  AND u.id <> b.id;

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
ALTER TABLE tax_categories ADD COLUMN IF NOT EXISTS tax_type varchar(50) NOT NULL DEFAULT 'SALES_TAX';
ALTER TABLE tax_categories ADD COLUMN IF NOT EXISTS scope varchar(50) NOT NULL DEFAULT 'FEDERAL_FBR';

INSERT INTO tax_categories (id, name, code, rate, calculation_type, tax_type, scope, is_exempt, is_active, store_id, date_created, last_updated)
SELECT gen_random_uuid(), s.name, s.code, s.rate, 'PERCENTAGE', s.tax_type, s.scope, s.is_exempt, true, NULL, now(), now()
FROM (VALUES
    ('Standard Sales Tax (GST 18%)',        'GST18',          18.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Third Schedule MRP Goods (18%)',      'THIRD_SCHED',   18.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Reduced Sales Tax (8th Sched 10%)',   'EIGHTH_SCHED_10',10.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Reduced Sales Tax (8th Sched 1%)',    'EIGHTH_SCHED_1',  1.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Zero Rated (5th Schedule)',           'ZERO_RATED',      0.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Exempt (6th Schedule)',               'EXEMPT',          0.0, 'SALES_TAX',             'FEDERAL_FBR',    true),
    ('Further Tax (4%)',                    'FURTHER4',        4.0, 'FURTHER_TAX',           'FEDERAL_FBR',    false),
    ('FED Carbonated Beverages (20%)',      'FED_BEV_20',     20.0, 'FED',                   'FEDERAL_FBR',    false),
    ('FED Juices and Syrups (20%)',         'FED_JUICE_20',   20.0, 'FED',                   'FEDERAL_FBR',    false),
    ('Punjab Sales Tax on Services (16%)',  'PRA_SERVICES_16',16.0, 'PROVINCIAL_SALES_TAX',  'PUNJAB_PRA',     false),
    ('Sindh Sales Tax on Services (15%)',   'SRB_SERVICES_15',15.0, 'PROVINCIAL_SALES_TAX',  'SINDH_SRB',      false),
    ('KP Sales Tax on Services (15%)',      'KPRA_SERVICES_15',15.0, 'PROVINCIAL_SALES_TAX',  'KP_KPRA',        false),
    ('Balochistan Sales Tax (15%)',         'BRA_SERVICES_15', 15.0, 'PROVINCIAL_SALES_TAX',  'BALOCHISTAN_BRA', false),
    ('Islamabad Sales Tax on Services (16%)','ICT_SERVICES_16',16.0, 'PROVINCIAL_SALES_TAX',  'FEDERAL_FBR',    false)
) AS s (name, code, rate, tax_type, scope, is_exempt)
ON CONFLICT (code) DO UPDATE
SET rate = EXCLUDED.rate,
    tax_type = EXCLUDED.tax_type,
    scope = EXCLUDED.scope,
    is_exempt = EXCLUDED.is_exempt,
    last_updated = now();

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

    ('EXTRA_TAX_2',
     'Extra Tax on Specified Supplies (2%)',
     'EXTRA_TAX',
     2.0000, 'VALUE', false, false, 'ALL', '2023-07-01',
     'Sales Tax Act 1990 s. 3(5)', 'FEDERAL_FBR', false),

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

