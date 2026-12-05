-- V24: Phase 2 tax model and data entry.
--
-- 1. Each product has exactly one sales tax treatment (products.tax_classification). Linked tax
--    categories no longer decide the rate; product_tax_categories is kept but unused for now.
--    Shelf prices include tax, so the treatment only decides how much of the price is tax.
-- 2. Units of measure are FBR's Digital Invoicing UOM list and nothing else. Packaging and alias
--    units (Box, Carton of 24, ml, tins, bags...) and their conversion columns are removed.
-- 3. Retail stores default to FBR's retail sandbox scenarios.

-- 1. Product tax treatment fields
-- Rate (percent, e.g. 10.0000) used only by REDUCED_RATED goods; other treatments have a fixed rate.
ALTER TABLE products ADD COLUMN IF NOT EXISTS sales_tax_rate numeric(18,4);
-- Item serial number within the SRO / schedule (FBR sroItemSerialNo).
ALTER TABLE products ADD COLUMN IF NOT EXISTS sro_item_serial_no varchar(100);
ALTER TABLE sale_items ADD COLUMN IF NOT EXISTS sro_item_serial_no varchar(100);

-- 2. FBR units only. There is no real data to preserve: any product on a removed unit is moved to
-- Pieces so the foreign key allows the delete.
ALTER TABLE units_of_measures DROP COLUMN IF EXISTS base_unit_id;
ALTER TABLE units_of_measures DROP COLUMN IF EXISTS conversion_factor;
ALTER TABLE units_of_measures DROP COLUMN IF EXISTS is_fbr_standard;

UPDATE products
SET units_of_measure_id = (SELECT id FROM units_of_measures WHERE code = 'pcs')
WHERE units_of_measure_id IN (
    SELECT id FROM units_of_measures
    WHERE fbr_uom_code IS NULL
       OR fbr_uom_code NOT IN (
           'U1000003', 'U1000004', 'U1000005', 'U1000006', 'U1000008', 'U1000009', 'U1000011',
           'U1000013', 'U1000046', 'U1000048', 'U1000053', 'U1000055', 'U1000057', 'U1000059',
           'U1000061', 'U1000063', 'U1000065', 'U1000067', 'U1000069', 'U1000071', 'U1000073',
           'U1000075', 'U1000077', 'U1000079', 'U1000081', 'U1000083', 'U1000085', 'U1000087',
           'U1000088')
       OR code NOT IN (
           'pcs', 'kg', 'g', 'l', '40kg', 'pack', 'dz', 'mt', 'm', 'pair', 'set', 'sq_yd', 'kwh',
           'mmbtu', 'carat', 'm3', 'gal', 'alt_kg', 'lb', 'log', 'sq_ft', 'sq_m', 'k_unit', 'mw',
           'ft', 'bbl', 'num', 'bl', 'other'));

DELETE FROM units_of_measures
WHERE code NOT IN (
    'pcs', 'kg', 'g', 'l', '40kg', 'pack', 'dz', 'mt', 'm', 'pair', 'set', 'sq_yd', 'kwh',
    'mmbtu', 'carat', 'm3', 'gal', 'alt_kg', 'lb', 'log', 'sq_ft', 'sq_m', 'k_unit', 'mw',
    'ft', 'bbl', 'num', 'bl', 'other');

-- 3. Retail sandbox scenarios: SN026/27/28 (sale to end consumer by retailers at standard rate,
-- 3rd Schedule and reduced rate) and SN008 (3rd Schedule goods).
ALTER TABLE store_fbr_settings ALTER COLUMN assigned_scenario_ids SET DEFAULT 'SN026,SN027,SN028,SN008';
UPDATE store_fbr_settings
SET assigned_scenario_ids = 'SN026,SN027,SN028,SN008'
WHERE assigned_scenario_ids IS NULL OR assigned_scenario_ids = 'SN001';
