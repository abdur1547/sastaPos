-- Seeds default business settings, store, store owner, cashier, and store FBR settings if not present.
-- If an existing store is present, uses the first store and ensures missing users/settings are populated.
-- Idempotent.

\if :{?store_id}
\else
  \set store_id 'NULL'
\endif

BEGIN;

-- 1. Create baseline business settings only if no store exists
INSERT INTO business_settings (
    id, invoice_prefix, invoice_number_start, next_invoice_number,
    receipt_footer, date_created, last_updated
)
SELECT 'a0000000-0000-0000-0000-000000000001'::uuid, 'INV-', 1000, 1001,
       'Thank you for shopping with us! FBR Digital Invoicing Enabled.',
       now(), now()
WHERE NOT EXISTS (SELECT 1 FROM stores);

-- 2. Create baseline store only if no store exists
INSERT INTO stores (
    id, name, ntn, strn, address, currency_code, timezone,
    status, sales_tax_registration_status, taxpayer_category,
    seller_province_code, is_withholding_agent, store_settings_id,
    date_created, last_updated
)
SELECT 'b0000000-0000-0000-0000-000000000001'::uuid,
       'Al-Madina Super Store & Wholesale',
       '1234567-8',
       '3277876112233',
       'Plot 45, Commercial Market, Gulberg III, Lahore',
       'PKR',
       'Asia/Karachi',
       'ACTIVE',
       'REGISTERED',
       'COMPANY',
       'PB',
       false,
       'a0000000-0000-0000-0000-000000000001'::uuid,
       now(), now()
WHERE NOT EXISTS (SELECT 1 FROM stores);

-- 3. Seed default owner & cashier users for the store (Password: Password123)
WITH target AS (
    SELECT COALESCE((:store_id)::uuid, (SELECT id FROM stores ORDER BY date_created LIMIT 1)) AS id
)
INSERT INTO users (
    id, name, email, password_hash, role, status,
    store_id, date_created, last_updated
)
SELECT gen_random_uuid(), s.name, s.email,
       '$2b$12$L.R80dWPPB6GeWNSfX.UOOWH/eTZnW.C90UxX3bYY3zuEiN4GUIGG', -- BCrypt for Password123
       s.role, 'ACTIVE', t.id, now(), now()
FROM (VALUES
    ('Store Owner',       'owner@sastapos.pk',   'OWNER'),
    ('Cashier Counter 1', 'cashier@sastapos.pk', 'CASHIER')
) AS s (name, email, role)
CROSS JOIN target t
WHERE t.id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM users u WHERE lower(u.email) = lower(s.email))
ON CONFLICT (email) DO NOTHING;

-- 4. Seed store_fbr_settings singleton for the store if not present
WITH target AS (
    SELECT COALESCE((:store_id)::uuid, (SELECT id FROM stores ORDER BY date_created LIMIT 1)) AS id
)
INSERT INTO store_fbr_settings (
    id, store_id, registration_status, reporting_enabled,
    environment, integration_provider, business_activity,
    sector, onboarding_status, onboarding_step, assigned_scenario_ids,
    seller_province_code, default_sale_type_id, config_version,
    dispatch_generation, created_at, updated_at
)
SELECT gen_random_uuid(), s.id, s.sales_tax_registration_status, false,
       'SANDBOX', 'DIRECT_FBR', 'RETAIL_AND_WHOLESALE', 'FMCG',
       'NOT_STARTED', 1, 'SN001', s.seller_province_code, 'DEBIT', 1, 1,
       now(), now()
FROM stores s
JOIN target t ON t.id = s.id
WHERE NOT EXISTS (SELECT 1 FROM store_fbr_settings fs WHERE fs.store_id = s.id)
ON CONFLICT (store_id) DO NOTHING;

COMMIT;

