-- Global statutory tax categories (store_id NULL, system-wide, visible to every store). Idempotent.
-- Reflects Pakistan Sales Tax Act 1990, Federal Excise Act 2005, and Provincial Sales Tax on Services Acts.

ALTER TABLE tax_categories ADD COLUMN IF NOT EXISTS tax_type varchar(50) NOT NULL DEFAULT 'SALES_TAX';
ALTER TABLE tax_categories ADD COLUMN IF NOT EXISTS scope varchar(50) NOT NULL DEFAULT 'FEDERAL_FBR';

INSERT INTO tax_categories (id, name, code, rate, calculation_type, tax_type, scope, is_exempt, is_active, store_id, date_created, last_updated)
SELECT gen_random_uuid(), s.name, s.code, s.rate, 'PERCENTAGE', s.tax_type, s.scope, s.is_exempt, true, NULL, now(), now()
FROM (VALUES
    -- Federal Sales Tax (Sales Tax Act 1990)
    ('Standard Sales Tax (GST 18%)',        'GST18',          18.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Third Schedule MRP Goods (18%)',      'THIRD_SCHED',   18.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Reduced Sales Tax (8th Sched 10%)',   'EIGHTH_SCHED_10',10.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Reduced Sales Tax (8th Sched 1%)',    'EIGHTH_SCHED_1',  1.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Zero Rated (5th Schedule)',           'ZERO_RATED',      0.0, 'SALES_TAX',             'FEDERAL_FBR',    false),
    ('Exempt (6th Schedule)',               'EXEMPT',          0.0, 'SALES_TAX',             'FEDERAL_FBR',    true),
    ('Further Tax (4%)',                    'FURTHER4',        4.0, 'FURTHER_TAX',           'FEDERAL_FBR',    false),

    -- Federal Excise Duty (Federal Excise Act 2005)
    ('FED Carbonated Beverages (20%)',      'FED_BEV_20',     20.0, 'FED',                   'FEDERAL_FBR',    false),
    ('FED Juices and Syrups (20%)',         'FED_JUICE_20',   20.0, 'FED',                   'FEDERAL_FBR',    false),

    -- Provincial Sales Tax on Services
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
