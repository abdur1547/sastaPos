-- Removes dev seed data (products, dev parties and their stock movements). Reference data seeded
-- by migrations (units, tax categories, tax rules) is kept.
-- Safe for development reset; preserves production, sales, payments, and user-created data.
BEGIN;

-- 1. Remove dev seeded products & stock movements (identified by 8888% barcode)
CREATE TEMP TABLE seeded_products AS
SELECT id FROM products
WHERE barcode LIKE '8888%';

DELETE FROM stock_movements WHERE product_id IN (SELECT id FROM seeded_products);
DELETE FROM product_tax_categories WHERE product_id IN (SELECT id FROM seeded_products);
DELETE FROM products WHERE id IN (SELECT id FROM seeded_products);

-- 2. Remove dev seeded customers only if they have no sales or ledger history
DELETE FROM customers
WHERE name IN (
    'Metro Cash & Carry Ltd',
    'Carrefour / Hyperstar Pakistan',
    'Bismillah Karyana Store (Akram Khan)',
    'Al-Rehman Super Store (Tariq Jamil)',
    'Madina Traders (Tariq Mehmood)',
    'Ghazi General Store',
    'Cash Walk-in Customer',
    'District Health Authority Lahore',
    'Shaukat Khanum Memorial Trust',
    'Sindh Super Mart',
    'Peshawar Wholesale Center',
    'Quetta Trading Company'
)
AND NOT EXISTS (SELECT 1 FROM sales s WHERE s.customer_id = customers.id)
AND NOT EXISTS (SELECT 1 FROM ledger_entries l WHERE l.customer_id = customers.id);

-- 3. Remove dev seeded vendors only if they have no payments or ledger history
DELETE FROM vendors
WHERE name IN (
    'Unilever Pakistan Ltd',
    'Nestlé Pakistan Ltd',
    'Engro Foods (FrieslandCampina)',
    'Shan Foods (Pvt) Ltd',
    'National Foods Ltd',
    'Dalda Foods Limited',
    'Pepsi-Cola Bottlers (Private) Ltd',
    'Punjab Rice Mills & Wholesalers',
    'Packages Limited',
    'Chaudhry Farm Fresh Produce'
)
AND NOT EXISTS (SELECT 1 FROM payments p WHERE p.vendor_id = vendors.id)
AND NOT EXISTS (SELECT 1 FROM ledger_entries l WHERE l.vendor_id = vendors.id);


COMMIT;
