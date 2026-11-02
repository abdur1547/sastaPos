-- Removes dev seed data (products, dev parties, test movements, and unused dev tax categories).
-- Safe for development reset; preserves production and user-created data.
BEGIN;

-- 1. Remove dev seeded products & stock movements
CREATE TEMP TABLE seeded_products AS
SELECT id FROM products
WHERE sku ~ '^(TEA|GRC|OIL|DRY|BEV|SNK|HOM|SPC|VEG|OLD|SRV)-\d{3}$' AND barcode LIKE '8888%';

DELETE FROM stock_movements WHERE product_id IN (SELECT id FROM seeded_products);
DELETE FROM product_tax_categories WHERE product_id IN (SELECT id FROM seeded_products);
DELETE FROM products WHERE id IN (SELECT id FROM seeded_products);

-- 2. Remove dev seeded customers & vendors
DELETE FROM customers
WHERE name IN (
    'Metro Cash & Carry Ltd',
    'Bismillah Karyana Store (Akram Khan)',
    'Madina Traders (Tariq Mehmood)',
    'Cash Walk-in Customer',
    'Ghazi General Store',
    'District Health Authority Lahore'
) AND NOT EXISTS (SELECT 1 FROM sales s WHERE s.customer_id = customers.id);

DELETE FROM vendors
WHERE name IN (
    'Unilever Pakistan Ltd',
    'Punjab Rice Mills & Wholesalers',
    'Chaudhry Farm Fresh Produce'
) AND NOT EXISTS (SELECT 1 FROM payments p WHERE p.vendor_id = vendors.id);

-- 3. Remove dev seeded tax categories only if not used by remaining products
DELETE FROM tax_categories tc
WHERE tc.code IN (
    'GST18', 'THIRD_SCHED', 'EIGHTH_SCHED_10', 'EIGHTH_SCHED_1',
    'ZERO_RATED', 'EXEMPT', 'FURTHER4', 'FED_BEV_20', 'FED_JUICE_20',
    'PRA_SERVICES_16', 'SRB_SERVICES_15', 'KPRA_SERVICES_15',
    'BRA_SERVICES_15', 'ICT_SERVICES_16', 'GST10', 'FURTHER3', 'ZERO'
)
AND NOT EXISTS (SELECT 1 FROM product_tax_categories p WHERE p.tax_category_id = tc.id);

COMMIT;
