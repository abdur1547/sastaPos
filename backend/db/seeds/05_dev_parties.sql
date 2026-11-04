-- Dev seed: Representative wholesale and retail customers & vendors for the FIRST store.
-- Models real Pakistan tax profiles (Registered Corporate Filer, Unregistered Trader, Walk-in, Withholding Agent, FMCG Manufacturer).
-- Idempotent: skips parties that already exist by name in the store or globally by phone number.

\if :{?store_id}
\else
  \set store_id 'NULL'
\endif

BEGIN;

-- Ensure required columns exist
ALTER TABLE customers ADD COLUMN IF NOT EXISTS strn varchar(255);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS sales_tax_registration_status varchar(50) DEFAULT 'UNREGISTERED';
ALTER TABLE customers ADD COLUMN IF NOT EXISTS cnic varchar(50);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS buyer_type varchar(50) DEFAULT 'BUSINESS';
ALTER TABLE customers ADD COLUMN IF NOT EXISTS is_withholding_agent boolean DEFAULT false;
ALTER TABLE customers ADD COLUMN IF NOT EXISTS atl_status varchar(20) DEFAULT 'ACTIVE';
ALTER TABLE customers ADD COLUMN IF NOT EXISTS province_code varchar(10) DEFAULT 'PB';

ALTER TABLE vendors ADD COLUMN IF NOT EXISTS vendor_type varchar(50) DEFAULT 'DISTRIBUTOR';
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS is_withholding_agent boolean DEFAULT false;
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS atl_status varchar(20) DEFAULT 'ACTIVE';
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS province_code varchar(10) DEFAULT 'PB';

WITH target AS (
    SELECT COALESCE((:store_id)::uuid, (SELECT id FROM stores ORDER BY date_created LIMIT 1)) AS id
)
-- 1. Representative Wholesale & Retail Customers
INSERT INTO customers (
    id, name, phone_number, ntn, strn, cnic, sales_tax_registration_status,
    buyer_type, is_withholding_agent, atl_status, province_code, account_balance,
    status, store_id, date_created, last_updated
)
SELECT gen_random_uuid(), s.name, s.phone, s.ntn, s.strn, s.cnic, s.reg_status,
       s.buyer_type, s.is_wht, s.atl, s.province, 0.00, 'ACTIVE', t.id, now(), now()
FROM (VALUES
    -- Corporate Filers (Withholding Agents, Registered with STRN + NTN)
    ('Metro Cash & Carry Ltd',              '042-111786111', '9876543-2', '3277876123456', NULL,              'REGISTERED',   'BUSINESS',     true,  'ACTIVE',   'PB'),
    ('Carrefour / Hyperstar Pakistan',      '042-111497377', '8765432-1', '3277876554433', NULL,              'REGISTERED',   'BUSINESS',     true,  'ACTIVE',   'PB'),

    -- Registered Retailers & Traders (Registered with STRN, NTN, CNIC)
    ('Bismillah Karyana Store (Akram Khan)','0300-1234567', '2345678-9', '3277876654321', '35202-9988776-1', 'REGISTERED',   'BUSINESS',     false, 'ACTIVE',   'PB'),
    ('Al-Rehman Super Store (Tariq Jamil)', '0300-7654321', '3456789-1', '3277876887766', '35202-5544332-1', 'REGISTERED',   'BUSINESS',     false, 'ACTIVE',   'PB'),

    -- Unregistered Business Buyers (Withholding Tax / Further Tax applicable)
    ('Madina Traders (Tariq Mehmood)',      '0321-7654321', '3456789-0', NULL,            '35202-1234567-1', 'UNREGISTERED', 'BUSINESS',     false, 'ACTIVE',   'PB'),
    ('Ghazi General Store',                 '0333-5554433', NULL,        NULL,            '35201-9876543-3', 'UNREGISTERED', 'BUSINESS',     false, 'INACTIVE', 'PB'),

    -- Walk-in Consumer (Exempt from Further Tax)
    ('Cash Walk-in Customer',               NULL,           NULL,        NULL,            NULL,              'UNREGISTERED', 'END_CONSUMER', false, 'INACTIVE', 'PB'),

    -- Institutional / Government / Non-Profit Withholding Agents
    ('District Health Authority Lahore',    '042-99200000', '0000001-9', '3277876000001', NULL,              'REGISTERED',   'BUSINESS',     true,  'ACTIVE',   'PB'),
    ('Shaukat Khanum Memorial Trust',       '042-35905000', '0710123-4', '3277876009988', NULL,              'REGISTERED',   'BUSINESS',     true,  'ACTIVE',   'PB'),

    -- Inter-provincial Buyers (Sindh, KPK, Balochistan)
    ('Sindh Super Mart',                    '021-35889900', '4567890-1', '0101980765432', NULL,              'REGISTERED',   'BUSINESS',     false, 'ACTIVE',   'SD'),
    ('Peshawar Wholesale Center',           '091-5843210',  '5678901-2', NULL,            '17301-1234567-1', 'UNREGISTERED', 'BUSINESS',     false, 'ACTIVE',   'KP'),
    ('Quetta Trading Company',              '081-2821122',  '6789012-3', NULL,            '54400-1234567-1', 'UNREGISTERED', 'BUSINESS',     false, 'INACTIVE', 'BA')
) AS s (name, phone, ntn, strn, cnic, reg_status, buyer_type, is_wht, atl, province)
CROSS JOIN target t
WHERE t.id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM customers c
      WHERE (c.store_id = t.id AND lower(c.name) = lower(s.name))
         OR (s.phone IS NOT NULL AND c.phone_number = s.phone)
  )
ON CONFLICT DO NOTHING;

WITH target AS (
    SELECT COALESCE((:store_id)::uuid, (SELECT id FROM stores ORDER BY date_created LIMIT 1)) AS id
)
-- 2. Representative Wholesale Vendors / Suppliers
INSERT INTO vendors (
    id, name, phone_number, address, ntn, strn, sales_tax_registration_status,
    vendor_type, is_withholding_agent, atl_status, province_code, account_balance,
    status, store_id, date_created, last_updated
)
SELECT gen_random_uuid(), s.name, s.phone, s.address, s.ntn, s.strn, s.reg_status,
       s.vtype, s.is_wht, s.atl, s.province, 0.00, 'ACTIVE', t.id, now(), now()
FROM (VALUES
    -- FMCG Brand Manufacturers
    ('Unilever Pakistan Ltd',              '021-111660660', 'Avari Plaza, Fatima Jinnah Road, Karachi',
     '0801234-5', '0101980500191', 'REGISTERED',   'MANUFACTURER',         true,  'ACTIVE', 'SD'),

    ('Nestlé Pakistan Ltd',                '042-111637853', '308 Upper Mall, Lahore',
     '0786543-2', '0301980600182', 'REGISTERED',   'MANUFACTURER',         true,  'ACTIVE', 'PB'),

    ('Engro Foods (FrieslandCampina)',     '021-111222444', 'Harbor Front Building, Clifton, Karachi',
     '1357924-6', '0101980900173', 'REGISTERED',   'MANUFACTURER',         true,  'ACTIVE', 'SD'),

    ('Shan Foods (Pvt) Ltd',               '021-35076666',  'Sector 23, Korangi Industrial Area, Karachi',
     '2468135-7', '0101980800164', 'REGISTERED',   'MANUFACTURER',         false, 'ACTIVE', 'SD'),

    ('National Foods Ltd',                 '021-111111635', 'F-133, SITE Area, Karachi',
     '3579246-8', '0101980700155', 'REGISTERED',   'MANUFACTURER',         false, 'ACTIVE', 'SD'),

    ('Dalda Foods Limited',                '021-111325325', 'Clifton Centre, Clifton, Karachi',
     '4680246-9', '0101980600146', 'REGISTERED',   'MANUFACTURER',         true,  'ACTIVE', 'SD'),

    ('Pepsi-Cola Bottlers (Private) Ltd',  '042-35756789',  'Kot Lakhpat Industrial Area, Lahore',
     '5566778-8', '0305870700515', 'REGISTERED',   'MANUFACTURER',         true,  'ACTIVE', 'PB'),

    -- Wholesale Commodity Traders & Packaging
    ('Punjab Rice Mills & Wholesalers',    '042-37912345',  'Badami Bagh Wholesale Grain Market, Lahore',
     '1122334-4', '0302870400282', 'REGISTERED',   'WHOLESALER',           false, 'ACTIVE', 'PB'),

    ('Packages Limited',                   '042-35811541',  'Shahrah-e-Roomi, PO Amer Sidhu, Lahore',
     '3344556-6', '0304870600404', 'REGISTERED',   'MANUFACTURER',         true,  'ACTIVE', 'PB'),

    -- Agricultural Farm Direct Producer
    ('Chaudhry Farm Fresh Produce',        '0301-4433221',  'Depalpur Road, Okara',
     NULL,        NULL,            'UNREGISTERED', 'AGRICULTURAL_PRODUCER', false, 'ACTIVE', 'PB')
) AS s (name, phone, address, ntn, strn, reg_status, vtype, is_wht, atl, province)
CROSS JOIN target t
WHERE t.id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM vendors v
      WHERE (v.store_id = t.id AND lower(v.name) = lower(s.name))
         OR (s.phone IS NOT NULL AND v.phone_number = s.phone)
  )
ON CONFLICT DO NOTHING;

COMMIT;
