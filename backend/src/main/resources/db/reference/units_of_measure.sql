-- Global units of measure (reference data shared by every store): exactly FBR's Digital
-- Invoicing UOM list (GET /pdi/v1/uom). fbr_uom_description is sent to FBR as "uoM" and is
-- case-sensitive, so it must match FBR's spelling exactly.
-- Executed on every backend start by UnitsOfMeasureSeeder. Idempotent: existing rows (matched by
-- code or name) are never modified, so administrator edits are preserved.

-- Profiles that build the schema with Hibernate (dev/staging) never run Flyway's V24, so remove the
-- packaging/alias unit model here too. All of these are no-ops once V24 has run.
ALTER TABLE units_of_measures DROP COLUMN IF EXISTS base_unit_id;
ALTER TABLE units_of_measures DROP COLUMN IF EXISTS conversion_factor;
ALTER TABLE units_of_measures DROP COLUMN IF EXISTS is_fbr_standard;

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
) AS s (name, code, allows_fraction, fbr_code, fbr_desc)
ON CONFLICT DO NOTHING;

-- Remove every unit that is not on FBR's list. Products still on one move to Pieces first so the
-- foreign key allows the delete.
UPDATE products
SET units_of_measure_id = (SELECT id FROM units_of_measures WHERE code = 'pcs')
WHERE units_of_measure_id IN (
    SELECT id FROM units_of_measures
    WHERE code NOT IN (
        'pcs', 'kg', 'g', 'l', '40kg', 'pack', 'dz', 'mt', 'm', 'pair', 'set', 'sq_yd', 'kwh',
        'mmbtu', 'carat', 'm3', 'gal', 'alt_kg', 'lb', 'log', 'sq_ft', 'sq_m', 'k_unit', 'mw',
        'ft', 'bbl', 'num', 'bl', 'other'));

DELETE FROM units_of_measures
WHERE code NOT IN (
    'pcs', 'kg', 'g', 'l', '40kg', 'pack', 'dz', 'mt', 'm', 'pair', 'set', 'sq_yd', 'kwh',
    'mmbtu', 'carat', 'm3', 'gal', 'alt_kg', 'lb', 'log', 'sq_ft', 'sq_m', 'k_unit', 'mw',
    'ft', 'bbl', 'num', 'bl', 'other');
