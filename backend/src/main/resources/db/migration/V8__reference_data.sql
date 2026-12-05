-- V8: global reference data shared by every store.

-- Units of measure: exactly FBR's Digital Invoicing UOM list (GET /pdi/v1/uom).
-- fbr_uom_description is sent to FBR as "uoM" and is case-sensitive, so it must match FBR's spelling.
INSERT INTO units_of_measures (id, name, code, allows_fraction, is_active, fbr_uom_code, fbr_uom_description, date_created, last_updated)
SELECT gen_random_uuid(), s.name, s.code, s.allows_fraction, true, s.fbr_code, s.fbr_desc, now(), now()
FROM (VALUES
    ('Pieces',          'pcs',     false, 'U1000069', 'Pieces'),
    ('Kilogram',        'kg',      true,  'U1000013', 'KG'),
    ('Gram',            'g',       true,  'U1000059', 'Gram'),
    ('Liter',           'l',       true,  'U1000009', 'Liter'),
    ('Maund (40KG)',    '40kg',    true,  'U1000008', '40KG'),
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
) AS s (name, code, allows_fraction, fbr_code, fbr_desc);

-- Statutory tax categories: Sales Tax Act 1990, Federal Excise Act 2005 and the provincial
-- Sales Tax on Services Acts.
INSERT INTO tax_categories (id, name, code, rate, calculation_type, tax_type, scope, is_exempt, is_active, date_created, last_updated)
SELECT gen_random_uuid(), s.name, s.code, s.rate, 'PERCENTAGE', s.tax_type, s.scope, s.is_exempt, true, now(), now()
FROM (VALUES
    -- Federal Sales Tax (Sales Tax Act 1990)
    ('Standard Sales Tax (GST 18%)',         'GST18',            18.0, 'SALES_TAX',            'FEDERAL_FBR',     false),
    ('Third Schedule MRP Goods (18%)',       'THIRD_SCHED',      18.0, 'SALES_TAX',            'FEDERAL_FBR',     false),
    ('Reduced Sales Tax (8th Sched 10%)',    'EIGHTH_SCHED_10',  10.0, 'SALES_TAX',            'FEDERAL_FBR',     false),
    ('Reduced Sales Tax (8th Sched 1%)',     'EIGHTH_SCHED_1',    1.0, 'SALES_TAX',            'FEDERAL_FBR',     false),
    ('Zero Rated (5th Schedule)',            'ZERO_RATED',        0.0, 'SALES_TAX',            'FEDERAL_FBR',     false),
    ('Exempt (6th Schedule)',                'EXEMPT',            0.0, 'SALES_TAX',            'FEDERAL_FBR',     true),
    ('Further Tax (4%)',                     'FURTHER4',          4.0, 'FURTHER_TAX',          'FEDERAL_FBR',     false),
    -- Federal Excise Duty (Federal Excise Act 2005)
    ('FED Carbonated Beverages (20%)',       'FED_BEV_20',       20.0, 'FED',                  'FEDERAL_FBR',     false),
    ('FED Juices and Syrups (20%)',          'FED_JUICE_20',     20.0, 'FED',                  'FEDERAL_FBR',     false),
    -- Provincial Sales Tax on Services
    ('Punjab Sales Tax on Services (16%)',   'PRA_SERVICES_16',  16.0, 'PROVINCIAL_SALES_TAX', 'PUNJAB_PRA',      false),
    ('Sindh Sales Tax on Services (15%)',    'SRB_SERVICES_15',  15.0, 'PROVINCIAL_SALES_TAX', 'SINDH_SRB',       false),
    ('KP Sales Tax on Services (15%)',       'KPRA_SERVICES_15', 15.0, 'PROVINCIAL_SALES_TAX', 'KP_KPRA',         false),
    ('Balochistan Sales Tax (15%)',          'BRA_SERVICES_15',  15.0, 'PROVINCIAL_SALES_TAX', 'BALOCHISTAN_BRA', false),
    ('Islamabad Sales Tax on Services (16%)','ICT_SERVICES_16',  16.0, 'PROVINCIAL_SALES_TAX', 'FEDERAL_FBR',     false)
) AS s (name, code, rate, tax_type, scope, is_exempt);

-- Statutory tax rules.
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
) AS s (code, name, tax_type, rate, basis, unreg_only, wht_only, category, eff_from, sro, jurisdiction, is_default);
