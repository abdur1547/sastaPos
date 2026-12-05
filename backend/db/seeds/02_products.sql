-- Dev seed: Comprehensive grocery, wholesale, and FMCG store product catalogue.
-- Override target store with:  psql -v store_id="'<uuid>'" -f 02_products.sql
-- Requires 02_units_of_measure.sql. Each product has one sales tax treatment (tax_class); shelf
-- prices include tax. SRO item numbers below are dev placeholders: use the real ones from the SRO.
-- Idempotent: skips products that already exist in the target store by sku, barcode, pct_code, or name.

\if :{?store_id}
\else
  \set store_id 'NULL'
\endif

BEGIN;

-- Ensure schema columns exist if migration has not run yet
ALTER TABLE products ADD COLUMN IF NOT EXISTS tax_basis varchar(50) DEFAULT 'TRANSACTION_VALUE';
ALTER TABLE products ADD COLUMN IF NOT EXISTS retail_price numeric(18,2);
ALTER TABLE products ADD COLUMN IF NOT EXISTS tax_classification varchar(50) DEFAULT 'STANDARD_RATED';
ALTER TABLE products ADD COLUMN IF NOT EXISTS sro_schedule_no varchar(100);
ALTER TABLE products ADD COLUMN IF NOT EXISTS sro_item_serial_no varchar(100);
ALTER TABLE products ADD COLUMN IF NOT EXISTS sales_tax_rate numeric(18,4);
ALTER TABLE products ADD COLUMN IF NOT EXISTS fed_applicable boolean DEFAULT false;
ALTER TABLE products ADD COLUMN IF NOT EXISTS fed_rate numeric(18,4) DEFAULT 0.0000;
ALTER TABLE products ADD COLUMN IF NOT EXISTS fed_calculation_type varchar(50) DEFAULT 'PERCENTAGE_OF_VALUE';
ALTER TABLE products ADD COLUMN IF NOT EXISTS average_cost numeric(18,6);
ALTER TABLE products ADD COLUMN IF NOT EXISTS inventory_value numeric(18,2);
ALTER TABLE products ADD COLUMN IF NOT EXISTS cost_status varchar(50) NOT NULL DEFAULT 'UNKNOWN';
ALTER TABLE products ALTER COLUMN cost_status SET DEFAULT 'UNKNOWN';

CREATE TEMP TABLE seed_products (
    name text, sku text, barcode text, pct_code text, description text,
    unit_price numeric(18,2), retail_price numeric(18,2), tax_basis text,
    tax_class text, fed_app boolean, fed_rate numeric(18,4), fed_calc_type text,
    stock numeric(18,2), status text, unit_code text, tax_code text
) ON COMMIT DROP;

INSERT INTO seed_products VALUES
 -- 1. Third Schedule MRP Goods (Sales Tax Act 1990 s. 3(2)(a) - Tax calculated on Retail Price MRP)
 ('Tapal Danedar Tea 190g',             'TEA-001', '8888001000011', '0902.3000', 'Black tea leaves, 190g pack',        420.00,  450.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 48,    'ACTIVE', 'pack', 'THIRD_SCHED'),
 ('Lipton Yellow Label Tea 95g',        'TEA-002', '8888001000028', '0902.3001', 'Black tea, 95g pack',                 245.00,  260.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 3,     'ACTIVE', 'pack', 'THIRD_SCHED'),
 ('Vital Tea 430g',                     'TEA-003', '8888001000035', '0902.4000', 'Black tea, 430g pack',                 780.00,  830.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 22,    'ACTIVE', 'pack', 'THIRD_SCHED'),
 ('Surf Excel 1kg',                     'HOM-001', '8888007000011', '3402.2000', 'Laundry detergent powder, 1kg',        560.00,  620.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 38,    'ACTIVE', 'pack', 'THIRD_SCHED'),
 ('Ariel Washing Powder 1kg',           'HOM-011', '8888007000110', '3402.2001', 'Detergent powder with stain remover',  580.00,  640.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 30,    'ACTIVE', 'pack', 'THIRD_SCHED'),
 ('Lifebuoy Soap 130g',                 'HOM-002', '8888007000028', '3401.1100', 'Antibacterial bath soap',              120.00,  135.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 150,   'ACTIVE', 'pcs',  'THIRD_SCHED'),
 ('Safeguard Soap 140g',                'HOM-003', '8888007000035', '3401.1101', 'Bath soap with germ protection',       135.00,  150.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 5,     'ACTIVE', 'pcs',  'THIRD_SCHED'),
 ('Lux Rose Soap 140g',                 'HOM-012', '8888007000127', '3401.1102', 'Fragrant beauty soap',                 130.00,  145.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 75,    'ACTIVE', 'pcs',  'THIRD_SCHED'),
 ('Head & Shoulders Shampoo 360ml',     'HOM-004', '8888007000042', '3305.1000', 'Anti-dandruff shampoo, 360ml',         780.00,  850.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 20,    'ACTIVE', 'pcs',  'THIRD_SCHED'),
 ('Sunsilk Black Shine Shampoo 360ml',  'HOM-013', '8888007000134', '3305.1001', 'Hair shampoo, 360ml',                  740.00,  810.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 25,    'ACTIVE', 'pcs',  'THIRD_SCHED'),
 ('Colgate Toothpaste 150g',            'HOM-005', '8888007000059', '3306.1000', 'Total dental hygiene fluoride paste',  290.00,  320.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 45,    'ACTIVE', 'pcs',  'THIRD_SCHED'),
 ('Close Up Red Hot Toothpaste 140g',   'HOM-014', '8888007000141', '3306.1001', 'Gel toothpaste',                       270.00,  300.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 40,    'ACTIVE', 'pcs',  'THIRD_SCHED'),
 ('Peek Freans Gluco Biscuits',         'SNK-003', '8888006000032', '1905.3100', 'Glucose biscuits family pack',          70.00,   80.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 6,     'ACTIVE', 'pack',  'THIRD_SCHED'),
 ('Peek Freans Sooper Biscuits',        'SNK-006', '8888006000063', '1905.3102', 'Egg & milk cookies family pack',        80.00,   90.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 50,    'ACTIVE', 'pack',  'THIRD_SCHED'),
 ('Oreo Biscuits 6-Pack',               'SNK-004', '8888006000049', '1905.3101', 'Cream-filled biscuits pack',            90.00,  100.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 64,    'ACTIVE', 'pack', 'THIRD_SCHED'),
 ('Dairy Milk Chocolate 40g',           'SNK-005', '8888006000056', '1806.3200', 'Milk chocolate bar',                   150.00,  170.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 0,     'ACTIVE', 'pcs',  'THIRD_SCHED'),
 ('KitKat 4-Finger 41.5g',              'SNK-007', '8888006000070', '1806.3201', 'Crispy wafer chocolate bar',           180.00,  200.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 35,    'ACTIVE', 'pcs',  'THIRD_SCHED'),

 -- 2. Federal Excise Duty (FED 20%) + Sales Tax (18%) Items
 ('Pepsi 1.5L',                         'BEV-001', '8888005000012', '2202.1010', 'Carbonated soft drink, 1.5L bottle',   190.00,  200.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', true, 20.0, 'PERCENTAGE_OF_VALUE', 96,    'ACTIVE', 'pcs',  'GST18'),
 ('Coca-Cola 345ml Can',                'BEV-002', '8888005000029', '2202.1011', 'Carbonated soft drink can, 345ml',     110.00,  120.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', true, 20.0, 'PERCENTAGE_OF_VALUE', 144,   'ACTIVE', 'pcs',  'GST18'),
 ('7Up 1.5L',                           'BEV-006', '8888005000067', '2202.1012', 'Lemon-lime carbonated drink, 1.5L',    190.00,  200.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', true, 20.0, 'PERCENTAGE_OF_VALUE', 72,    'ACTIVE', 'pcs',  'GST18'),
 ('Sting Berry Energy Drink 300ml',     'BEV-007', '8888005000074', '2202.9900', 'Energy drink, 300ml bottle',            90.00,  100.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', true, 20.0, 'PERCENTAGE_OF_VALUE', 120,   'ACTIVE', 'pcs',  'GST18'),
 ('Shezan Mango Juice 1L',              'BEV-004', '8888005000043', '2009.8990', 'Mango fruit drink, 1L tetra pack',     270.00,  300.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', true, 20.0, 'PERCENTAGE_OF_VALUE', 2,     'ACTIVE', 'pack', 'GST18'),
 ('Nestle Fruita Vitals Apple 1L',      'BEV-008', '8888005000081', '2009.7900', 'Pure apple juice, 1L tetra pack',      320.00,  350.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', true, 20.0, 'PERCENTAGE_OF_VALUE', 40,    'ACTIVE', 'pack', 'GST18'),

 -- 3. Standard Rated FMCG Goods (18% Sales Tax on transaction value)
 ('Iodized Salt 800g',                  'GRC-007', '8888002000072', '2501.0010', 'Refined table salt, 800g',              70.00,   80.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 90,    'ACTIVE', 'pack', 'GST18'),
 ('Dalda Cooking Oil 1L',               'OIL-001', '8888003000019', '1511.9000', 'Pure cooking oil, 1L pouch',           620.00,  660.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 75,    'ACTIVE', 'pack',  'GST18'),
 ('Habib Banaspati Ghee 1kg',           'OIL-002', '8888003000026', '1516.2000', 'Hydrogenated vegetable ghee, 1kg',     590.00,  630.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 0,     'ACTIVE', 'pack',  'GST18'),
 ('Mezan Canola Oil 1L',                'OIL-004', '8888003000040', '1512.1900', 'Canola cooking oil pouch, 1L',         630.00,  670.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 50,    'ACTIVE', 'pack',  'GST18'),
 ('Mustard Oil 500ml',                  'OIL-003', '8888003000033', '1514.1100', 'Sarson oil bottle, 500ml',             410.00,  450.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 12,    'ACTIVE', 'pcs',  'GST18'),
 ('Everyday Milk Powder 900g',          'DRY-003', '8888004000039', '0402.2100', 'Tea whitener powder, 900g',           1290.00, 1380.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 5,     'ACTIVE', 'pack', 'GST18'),
 ('Nestle Yogurt 400g',                 'DRY-004', '8888004000046', '0403.1000', 'Sweet & plain yogurt tub',             180.00,  200.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 18,    'ACTIVE', 'pack', 'GST18'),
 ('Nestle Pure Life Water 1.5L',        'BEV-003', '8888005000036', '2201.1000', 'Bottled mineral water, 1.5L',           90.00,  100.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 300,   'ACTIVE', 'pcs',  'GST18'),
 ('Rooh Afza 800ml',                    'BEV-005', '8888005000050', '2106.9020', 'Traditional herbal rose syrup bottle',  540.00,  590.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 26,    'ACTIVE', 'pcs',  'GST18'),
 ('Lays Classic Chips 70g',             'SNK-001', '8888006000018', '2005.2000', 'Salted potato chips snack',             80.00,   90.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 110,   'ACTIVE', 'pack',  'GST18'),
 ('Kurkure Chutney Chaska 60g',         'SNK-002', '8888006000025', '1905.9090', 'Spicy corn curls snack',                60.00,   70.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 85,    'ACTIVE', 'pack',  'GST18'),
 ('Kolson Slanty Salted 40g',           'SNK-008', '8888006000087', '1905.9091', 'Crispy potato snack, 40g',              50.00,   60.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 90,    'ACTIVE', 'pack',  'GST18'),
 ('Knorr Chicken Noodles 66g',          'SNK-009', '8888006000094', '1902.3000', 'Instant chicken noodles pack',          65.00,   75.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 120,   'ACTIVE', 'pack',  'GST18'),
 ('National Tomato Ketchup 800g',       'CND-001', '8888012000014', '2103.2000', 'Tomato ketchup squeeze bottle',        370.00,  410.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 35,    'ACTIVE', 'pcs',  'GST18'),
 ('Harpic Toilet Cleaner 500ml',        'HOM-006', '8888007000066', '3808.9400', 'Disinfectant toilet cleaner',          310.00,  350.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 14,    'ACTIVE', 'pcs',  'GST18'),
 ('Dettol Antiseptic 250ml',            'HOM-007', '8888007000073', '3808.9401', 'Antiseptic disinfectant liquid',       360.00,  400.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 3,     'ACTIVE', 'pcs',  'GST18'),
 ('Tissue Roll (Pack of 4)',            'HOM-008', '8888007000080', '4818.1000', 'Soft bathroom tissue rolls pack',       260.00,  290.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 55,    'ACTIVE', 'pack', 'GST18'),
 ('Matchbox (Pack of 10)',              'HOM-009', '8888007000097', '3605.0000', 'Safety match boxes pack of 10',         50.00,   60.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 120,   'ACTIVE', 'pack', 'GST18'),
 ('Imported Cheese Slices 200g',        'DRY-006', '8888004000060', '0406.9000', 'Processed cheddar cheese slices',       640.00,  700.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 9,     'ACTIVE', 'pack', 'GST18'),
 ('Plastic Shopping Bags (100)',        'HOM-010', '8888007000103', '3923.2100', 'Retail shopping carrier bags pack',     220.00,  250.00, 'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 28,    'ACTIVE', 'pack', 'GST18'),

 -- 4. Reduced Rate Spices & Seasonings (8th Schedule 10%)
 ('Black Pepper Powder 100g',           'SPC-001', '8888008000016', '0904.2200', 'Ground black pepper, 100g pouch',       250.00,  280.00, 'TRANSACTION_VALUE', 'REDUCED_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 30,    'ACTIVE', 'pack',    'EIGHTH_SCHED_10'),
 ('Red Chilli Powder 200g',             'SPC-002', '8888008000023', '0904.2201', 'Ground red chilli spice, 200g',        190.00,  220.00, 'TRANSACTION_VALUE', 'REDUCED_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 52,    'ACTIVE', 'pack',    'EIGHTH_SCHED_10'),
 ('Turmeric Powder 100g',               'SPC-003', '8888008000030', '0910.3000', 'Ground turmeric (Haldi), 100g',        130.00,  150.00, 'TRANSACTION_VALUE', 'REDUCED_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 41,    'ACTIVE', 'pack',    'EIGHTH_SCHED_10'),
 ('Cumin Powder / Zeera 100g',          'SPC-005', '8888008000054', '0909.3200', 'Ground white cumin seed powder',        180.00,  210.00, 'TRANSACTION_VALUE', 'REDUCED_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 35,    'ACTIVE', 'pack',    'EIGHTH_SCHED_10'),
 ('National Biryani Masala 50g',        'SPC-004', '8888008000047', '2103.9090', 'Special recipe biryani spice mix',      105.00,  120.00, 'TRANSACTION_VALUE', 'REDUCED_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 1,     'ACTIVE', 'pack', 'EIGHTH_SCHED_10'),
 ('Shan Biryani Masala 50g',            'SPC-006', '8888008000061', '2103.9091', 'Bombay biryani recipe masala',         110.00,  125.00, 'TRANSACTION_VALUE', 'REDUCED_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 60,    'ACTIVE', 'pack', 'EIGHTH_SCHED_10'),
 ('Shan Korma Masala 50g',              'SPC-007', '8888008000078', '2103.9092', 'Mughlai korma curry mix',              110.00,  125.00, 'TRANSACTION_VALUE', 'REDUCED_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 45,    'ACTIVE', 'pack', 'EIGHTH_SCHED_10'),

 -- 5. Zero-Rated (5th Schedule) & Exempt (6th Schedule) Food Staples
 ('Sugar (loose)',                      'GRC-001', '8888002000010', '1701.9990', 'Refined white crystalline sugar',       165.00,  175.00, 'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 250.50,'ACTIVE', 'kg',    'ZERO_RATED'),
 ('Basmati Rice Super Kernel',          'GRC-002', '8888002000027', '1006.3090', 'Aromatic long grain basmati rice',      390.00,  420.00, 'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 180.00,'ACTIVE', 'kg',    'ZERO_RATED'),
 ('Atta (Wheat Flour) 10kg',            'GRC-003', '8888002000034', '1101.0000', 'Whole wheat chakki atta, 10kg bag',    1450.00, 1550.00, 'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 35,    'ACTIVE', 'pcs',   'ZERO_RATED'),
 ('Gram Flour (Besan) 1kg',             'GRC-004', '8888002000041', '1106.1000', 'Pure chickpea flour, 1kg pack',         320.00,  350.00, 'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 4,     'ACTIVE', 'pack',  'ZERO_RATED'),
 ('Red Lentils (Masoor Daal)',          'GRC-005', '8888002000058', '0713.4000', 'Split washed red lentils',             310.00,  340.00, 'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 60.25, 'ACTIVE', 'kg',    'ZERO_RATED'),
 ('Chickpeas (Kabuli Chana)',           'GRC-006', '8888002000065', '0713.2000', 'Large white chickpeas',                340.00,  370.00, 'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 42.00, 'ACTIVE', 'kg',    'ZERO_RATED'),
 ('Daal Moong Washed',                  'GRC-008', '8888002000089', '0713.3100', 'Yellow split moong pulse',              290.00,  320.00, 'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 55.00, 'ACTIVE', 'kg',    'ZERO_RATED'),
 ('Olpers Full Cream Milk 1L',          'DRY-001', '8888004000015', '0401.2000', 'Homogenized UHT milk, 1L pack',         295.00,  310.00, 'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 120,   'ACTIVE', 'pack',  'ZERO_RATED'),
 ('Nestle Milkpak 250ml',               'DRY-002', '8888004000022', '0401.2001', 'UHT standardized milk, 250ml',          95.00,  105.00, 'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 200,   'ACTIVE', 'pack',  'ZERO_RATED'),
 ('Farm Eggs',                          'DRY-005', '8888004000053', '0407.2100', 'Fresh poultry table eggs per dozen',    380.00,  410.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 40,    'ACTIVE', 'dz',    'EXEMPT'),
 ('Potatoes',                           'VEG-001', '8888009000013', '0701.9000', 'Fresh table potatoes',                  90.00,  100.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 80.75, 'ACTIVE', 'kg',    'EXEMPT'),
 ('Onions',                             'VEG-002', '8888009000020', '0703.1000', 'Fresh dry red onions',                 110.00,  125.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 65.50, 'ACTIVE', 'kg',    'EXEMPT'),
 ('Tomatoes',                           'VEG-003', '8888009000037', '0702.0000', 'Fresh red tomatoes',                    140.00,  160.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 0.00,  'ACTIVE', 'kg',    'EXEMPT'),
 ('Garlic Fresh',                       'VEG-005', '8888009000051', '0703.2000', 'Fresh garlic bulbs (Desi lehsan)',     450.00,  500.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 25.00, 'ACTIVE', 'kg',    'EXEMPT'),
 ('Ginger Fresh',                       'VEG-006', '8888009000068', '0709.9900', 'Fresh ginger root (Adrak)',            550.00,  600.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 18.50, 'ACTIVE', 'kg',    'EXEMPT'),
 ('Bananas',                            'VEG-004', '8888009000044', '0803.9000', 'Fresh bananas, per dozen',             180.00,  200.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 15,    'ACTIVE', 'dz',    'EXEMPT'),
 ('Apples Kala Kulu',                   'FRT-001', '8888013000013', '0808.1000', 'Crisp red apples, sold per kg',         280.00,  320.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 30.00, 'ACTIVE', 'kg',    'EXEMPT'),

 -- 6. Wholesale packs, sold as one piece each (FBR has no carton/crate unit)
 ('Tapal Danedar Tea Carton (24 Packs)','TEA-001-CTN','8888001000127','0902.3010','Wholesale master carton of 24 packs', 9800.00, 10800.00,'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 10,    'ACTIVE', 'pcs',   'THIRD_SCHED'),
 ('Dalda Cooking Oil Carton (12 Pouches)','OIL-001-CTN','8888003000118','1511.9010','Wholesale carton of 12 pouches',    7200.00, 7920.00,'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 15,  'ACTIVE', 'pcs',   'GST18'),
 ('Sugar 50KG Wholesale Bag',           'GRC-001-BAG','8888002000119','1701.9991','Refined white sugar 50kg gunny bag', 8000.00, 8500.00,'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 20,    'ACTIVE', 'pcs', 'ZERO_RATED'),
 ('Atta 20KG Commercial Bag',          'GRC-003-20K','8888002000126','1101.0001','Wheat flour 20kg composite bag',     2800.00, 3000.00,'TRANSACTION_VALUE', 'ZERO_RATED',    false, 0.0, 'PERCENTAGE_OF_VALUE', 25,    'ACTIVE', 'pcs', 'ZERO_RATED'),
 ('Habib Cooking Oil 16L Wholesale Tin','OIL-002-TIN','8888003000125','1516.2010','Commercial cooking oil 16L tin',     9200.00, 9800.00,'TRANSACTION_VALUE', 'STANDARD_RATED', false, 0.0, 'PERCENTAGE_OF_VALUE', 8,   'ACTIVE', 'pcs',  'GST18'),
 ('Pepsi 1.5L Crate (24 Bottles)',      'BEV-001-CRT','8888005000111','2202.1020','Returnable wholesale crate of 24',   4400.00, 4800.00,'TRANSACTION_VALUE', 'STANDARD_RATED', true, 20.0, 'PERCENTAGE_OF_VALUE', 12,  'ACTIVE', 'pcs', 'GST18'),
 ('Surf Excel Carton (12 Packs)',       'HOM-001-CTN','8888007000158','3402.2010','Master shipper carton of 12 x 1kg',   6500.00, 7440.00,'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 8,   'ACTIVE', 'pcs',   'THIRD_SCHED'),

 -- 7. Inactive / Special Service Items
 ('Old Brand Tea 50g (Discontinued)',   'OLD-001', '8888010000019', '0902.3002', 'Discontinued SKU for testing',        120.00,  130.00, 'RETAIL_PRICE', 'THIRD_SCHEDULE', false, 0.0, 'PERCENTAGE_OF_VALUE', 8,     'INACTIVE','pack', 'THIRD_SCHED'),
 ('Seasonal Dates Box 1kg',             'OLD-002', '8888010000026', '0804.1000', 'Out of season holiday dates box',      850.00,  950.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 0,     'INACTIVE','pcs',  'EXEMPT'),
 ('Phone Recharge Card Rs 100',         'SRV-001', '8888011000015', '8523.5100', 'Prepaid mobile scratch top-up card',   100.00,  100.00, 'TRANSACTION_VALUE', 'EXEMPT',        false, 0.0, 'PERCENTAGE_OF_VALUE', 500,   'ACTIVE',  'pcs',  'EXEMPT');

WITH target AS (
    SELECT COALESCE((:store_id)::uuid, (SELECT id FROM stores ORDER BY date_created LIMIT 1)) AS id
), inserted AS (
    INSERT INTO products (
        id, name, sku, barcode, pct_code, description, unit_price, retail_price,
        tax_basis, tax_classification, sales_tax_rate, sro_schedule_no, sro_item_serial_no,
        fed_applicable, fed_rate, fed_calculation_type,
        average_cost, inventory_value, cost_status,
        stock_quantity, status, units_of_measure_id, store_id, date_created, last_updated
    )
    SELECT gen_random_uuid(), s.name, s.sku, s.barcode, s.pct_code, s.description,
           s.unit_price,
           CASE WHEN s.tax_class = 'THIRD_SCHEDULE' THEN s.retail_price END,
           CASE WHEN s.tax_class = 'THIRD_SCHEDULE' THEN 'RETAIL_PRICE' ELSE 'TRANSACTION_VALUE' END,
           s.tax_class,
           CASE WHEN s.tax_class = 'REDUCED_RATED' THEN 10.0000 END,
           CASE s.tax_class
               WHEN 'REDUCED_RATED' THEN '8th Schedule Table I'
               WHEN 'ZERO_RATED' THEN '5th Schedule'
               WHEN 'EXEMPT' THEN '6th Schedule Table I'
           END,
           CASE WHEN s.tax_class IN ('REDUCED_RATED', 'ZERO_RATED', 'EXEMPT') THEN '1' END,
           s.fed_app, s.fed_rate,
           s.fed_calc_type,
           round((s.unit_price * 0.85)::numeric, 4),
           round((s.unit_price * 0.85 * s.stock)::numeric, 2),
           'KNOWN',
           s.stock, s.status, u.id, t.id, now(), now()
    FROM seed_products s
    JOIN units_of_measures u ON u.code = s.unit_code
    CROSS JOIN target t
    WHERE t.id IS NOT NULL
      AND NOT EXISTS (
          SELECT 1 FROM products p
          WHERE p.store_id = t.id
            AND (lower(p.pct_code) = lower(s.pct_code)
                 OR lower(p.sku) = lower(s.sku)
                 OR lower(p.barcode) = lower(s.barcode)
                 OR lower(p.name) = lower(s.name)))
    ON CONFLICT DO NOTHING
    RETURNING id, sku, store_id, stock_quantity, unit_price
)
INSERT INTO stock_movements (
    id, type, quantity, quantity_before, quantity_after, description,
    unit_cost, value_change, inventory_value_before, inventory_value_after,
    cost_status, reason, occurred_at,
    product_id, store_id, date_created, last_updated
)
SELECT gen_random_uuid(), 'ADJUSTMENT_IN', i.stock_quantity, 0, i.stock_quantity, 'Initial stock',
       round((i.unit_price * 0.85)::numeric, 4),
       round((i.unit_price * 0.85 * i.stock_quantity)::numeric, 2),
       0.00,
       round((i.unit_price * 0.85 * i.stock_quantity)::numeric, 2),
       'KNOWN', 'OPENING_STOCK', now(),
       i.id, i.store_id, now(), now()
FROM inserted i
WHERE i.stock_quantity <> 0;

COMMIT;
