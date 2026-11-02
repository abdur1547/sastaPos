-- Global units of measure: 30 official FBR statutory units + common wholesale packaging conversions.
-- Compatible with PRAL Technical Specification Section 4.3 and Pakistan wholesale trade practices. Idempotent.

BEGIN;

-- Ensure schema columns exist if migration has not run yet
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS fbr_uom_code varchar(20);
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS fbr_uom_description varchar(100);
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS is_fbr_standard boolean DEFAULT true;
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS base_unit_id uuid REFERENCES units_of_measures(id);
ALTER TABLE units_of_measures ADD COLUMN IF NOT EXISTS conversion_factor numeric(18,6) DEFAULT 1.000000;

-- 1. Insert/Update 30 Statutory FBR Base Units (is_fbr_standard = true, conversion_factor = 1.0)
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

-- 2. Preserved legacy dev unit aliases (supporting existing migrations & seed products)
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

-- 3. Commercial Wholesale Packaging Units (convert automatically to FBR base units)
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

-- 4. Wire base_unit_id FK for all packaging units
UPDATE units_of_measures u
SET base_unit_id = b.id
FROM units_of_measures b
WHERE u.base_unit_id IS NULL
  AND u.fbr_uom_code = b.fbr_uom_code
  AND b.is_fbr_standard = true
  AND u.id <> b.id;

COMMIT;

