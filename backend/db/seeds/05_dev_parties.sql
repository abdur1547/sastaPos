-- Dev seed: Representative wholesale customers and vendors for the FIRST store.
-- Models real Pakistan tax profiles (Registered Corporate Filer, Unregistered Trader, Walk-in, Withholding Agent, FMCG Manufacturer).
-- Idempotent.

\if :{?store_id}
\else
  \set store_id 'NULL'
\endif

BEGIN;

-- Ensure required columns exist
ALTER TABLE customers ADD COLUMN IF NOT EXISTS strn varchar(255);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS sales_tax_registration_status varchar(50) DEFAULT 'UNREGISTERED';
ALTER TABLE customers ADD COLUMN IF NOT EXISTS cnic varchar(50);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS buyer_type varchar(50) DEFAULT 'INDIVIDUAL';
ALTER TABLE customers ADD COLUMN IF NOT EXISTS is_withholding_agent boolean DEFAULT false;
ALTER TABLE customers ADD COLUMN IF NOT EXISTS atl_status varchar(20) DEFAULT 'INACTIVE';
ALTER TABLE customers ADD COLUMN IF NOT EXISTS province_code varchar(10) DEFAULT 'PB';

ALTER TABLE vendors ADD COLUMN IF NOT EXISTS vendor_type varchar(50) DEFAULT 'WHOLESALER';
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS is_withholding_agent boolean DEFAULT false;
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS atl_status varchar(20) DEFAULT 'ACTIVE';
ALTER TABLE vendors ADD COLUMN IF NOT EXISTS province_code varchar(10) DEFAULT 'PB';

WITH target AS (
    SELECT COALESCE((:store_id)::uuid, (SELECT id FROM stores ORDER BY date_created LIMIT 1)) AS id
)
-- 1. Representative Wholesale Customers
INSERT INTO customers (
    id, name, phone_number, ntn, strn, cnic, sales_tax_registration_status,
    buyer_type, is_withholding_agent, atl_status, province_code, account_balance,
    status, store_id, date_created, last_updated
)
SELECT gen_random_uuid(), s.name, s.phone, s.ntn, s.strn, s.cnic, s.reg_status,
       s.buyer_type, s.is_wht, s.atl, s.province, 0.00, 'ACTIVE', t.id, now(), now()
FROM (VALUES
    ('Metro Cash & Carry Ltd', '042-111786111', '9876543-2', '3277876123456', NULL,
     'REGISTERED', 'COMPANY', true, 'ACTIVE', 'PB'),

    ('Bismillah Karyana Store (Akram Khan)', '0300-1234567', '2345678-9', '3277876654321', '35202-9988776-1',
     'REGISTERED', 'INDIVIDUAL', false, 'ACTIVE', 'PB'),

    ('Madina Traders (Tariq Mehmood)', '0321-7654321', '3456789-0', NULL, '35202-1234567-1',
     'UNREGISTERED', 'INDIVIDUAL', false, 'ACTIVE', 'PB'),

    ('Cash Walk-in Customer', NULL, NULL, NULL, NULL,
     'UNREGISTERED', 'INDIVIDUAL', false, 'INACTIVE', 'PB'),

    ('Ghazi General Store', '0333-5554433', NULL, NULL, '35201-9876543-3',
     'UNREGISTERED', 'INDIVIDUAL', false, 'INACTIVE', 'PB'),

    ('District Health Authority Lahore', '042-99200000', '0000001-9', '3277876000001', NULL,
     'REGISTERED', 'WITHHOLDING_AGENT', true, 'ACTIVE', 'PB')
) AS s (name, phone, ntn, strn, cnic, reg_status, buyer_type, is_wht, atl, province)
CROSS JOIN target t
WHERE t.id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM customers c WHERE c.store_id = t.id AND c.name = s.name);

WITH target AS (
    SELECT COALESCE((:store_id)::uuid, (SELECT id FROM stores ORDER BY date_created LIMIT 1)) AS id
)
-- 2. Representative Wholesale Vendors
INSERT INTO vendors (
    id, name, phone_number, address, ntn, strn, sales_tax_registration_status,
    vendor_type, is_withholding_agent, atl_status, province_code, account_balance,
    status, store_id, date_created, last_updated
)
SELECT gen_random_uuid(), s.name, s.phone, s.address, s.ntn, s.strn, s.reg_status,
       s.vtype, s.is_wht, s.atl, s.province, 0.00, 'ACTIVE', t.id, now(), now()
FROM (VALUES
    ('Unilever Pakistan Ltd', '021-111660660', 'Avari Plaza, Fatima Jinnah Road, Karachi',
     '0801234-5', '0101980500191', 'REGISTERED', 'MANUFACTURER', true, 'ACTIVE', 'SD'),

    ('Punjab Rice Mills & Wholesalers', '042-37912345', 'Badami Bagh Wholesale Grain Market, Lahore',
     '1122334-4', '0302870400282', 'REGISTERED', 'WHOLESALER', false, 'ACTIVE', 'PB'),

    ('Chaudhry Farm Fresh Produce', '0301-4433221', 'Depalpur Road, Okara',
     NULL, NULL, 'UNREGISTERED', 'AGRICULTURAL_PRODUCER', false, 'ACTIVE', 'PB')
) AS s (name, phone, address, ntn, strn, reg_status, vtype, is_wht, atl, province)
CROSS JOIN target t
WHERE t.id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM vendors v WHERE v.store_id = t.id AND v.name = s.name);

COMMIT;

