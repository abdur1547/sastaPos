-- Versioned statutory tax rules (system-wide, managed exclusively by GLOBAL_ADMIN / migrations).
-- Enforces Pakistan Sales Tax Act 1990, 11th Schedule, and Income Tax Ordinance 2001 Section 153. Idempotent.

CREATE TABLE IF NOT EXISTS tax_rules (
    id UUID PRIMARY KEY,
    code VARCHAR(100) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    tax_type VARCHAR(50) NOT NULL,
    rate NUMERIC(18,4) NOT NULL,
    calculation_basis VARCHAR(50) NOT NULL DEFAULT 'VALUE',
    applies_to_unregistered_only BOOLEAN NOT NULL DEFAULT FALSE,
    applies_to_withholding_agents_only BOOLEAN NOT NULL DEFAULT FALSE,
    taxpayer_category VARCHAR(50) NOT NULL DEFAULT 'ALL',
    effective_from DATE NOT NULL,
    effective_to DATE,
    sro_reference VARCHAR(255),
    jurisdiction VARCHAR(50) NOT NULL DEFAULT 'FEDERAL_FBR',
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    date_created TIMESTAMPTZ NOT NULL,
    last_updated TIMESTAMPTZ NOT NULL
);

INSERT INTO tax_rules (
    id, code, name, tax_type, rate, calculation_basis,
    applies_to_unregistered_only, applies_to_withholding_agents_only,
    taxpayer_category, effective_from, effective_to, sro_reference,
    jurisdiction, is_default, date_created, last_updated
)
SELECT gen_random_uuid(), s.code, s.name, s.tax_type, s.rate, s.basis,
       s.unreg_only, s.wht_only, s.category, s.eff_from::date, NULL, s.sro,
       s.jurisdiction, s.is_default, now(), now()
FROM (VALUES
    ('GST_STD_18',
     'Standard Sales Tax (18%)',
     'SALES_TAX',
     18.0000, 'VALUE', false, false, 'ALL', '2023-02-14',
     'Sales Tax Act 1990 s. 3(1)', 'FEDERAL_FBR', true),

    ('FURTHER_TAX_4',
     'Further Tax on Unregistered Supplies (4%)',
     'FURTHER_TAX',
     4.0000, 'VALUE', true, false, 'ALL', '2023-07-01',
     'Sales Tax Act 1990 s. 3(1A)', 'FEDERAL_FBR', false),

    ('EXTRA_TAX_2',
     'Extra Tax on Specified Supplies (2%)',
     'EXTRA_TAX',
     2.0000, 'VALUE', false, false, 'ALL', '2023-07-01',
     'Sales Tax Act 1990 s. 3(5)', 'FEDERAL_FBR', false),

    ('ST_WHT_11TH_SCHED',
     'Sales Tax Withholding (1/5th)',
     'SALES_TAX_WITHHOLDING',
     3.6000, 'VALUE', false, true, 'ALL', '2020-07-01',
     '11th Schedule to Sales Tax Act 1990', 'FEDERAL_FBR', false),

    ('WHT_SEC153_CO_ATL',
     'WHT Goods Supply to Corporate Filer (5%)',
     'INCOME_TAX_WITHHOLDING',
     5.0000, 'VALUE', false, true, 'COMPANY', '2024-07-01',
     'Income Tax Ordinance 2001 s. 153(1)(a)', 'FEDERAL_FBR', false),

    ('WHT_SEC153_CO_NON_ATL',
     'WHT Goods Supply to Corporate Non-ATL (10%)',
     'INCOME_TAX_WITHHOLDING',
     10.0000, 'VALUE', false, true, 'COMPANY', '2024-07-01',
     'ITO 2001 s. 153 read with 10th Schedule', 'FEDERAL_FBR', false),

    ('WHT_SEC153_IND_ATL',
     'WHT Goods Supply to Individual/AOP Filer (5.5%)',
     'INCOME_TAX_WITHHOLDING',
     5.5000, 'VALUE', false, true, 'INDIVIDUAL', '2024-07-01',
     'Income Tax Ordinance 2001 s. 153(1)(a)', 'FEDERAL_FBR', false),

    ('WHT_SEC153_IND_NON_ATL',
     'WHT Goods Supply to Individual/AOP Non-ATL (11%)',
     'INCOME_TAX_WITHHOLDING',
     11.0000, 'VALUE', false, true, 'INDIVIDUAL', '2024-07-01',
     'ITO 2001 s. 153 read with 10th Schedule', 'FEDERAL_FBR', false),

    ('WHT_SEC153_FMCG_DIST',
     'WHT FMCG Wholesale Concession (2%)',
     'INCOME_TAX_WITHHOLDING',
     2.0000, 'VALUE', false, true, 'ALL', '2024-07-01',
     'ITO 2001 2nd Sched Part II Cl 24B', 'FEDERAL_FBR', false)
) AS s (code, name, tax_type, rate, basis, unreg_only, wht_only, category, eff_from, sro, jurisdiction, is_default)
ON CONFLICT (code) DO UPDATE
SET rate = EXCLUDED.rate,
    name = EXCLUDED.name,
    tax_type = EXCLUDED.tax_type,
    calculation_basis = EXCLUDED.calculation_basis,
    applies_to_unregistered_only = EXCLUDED.applies_to_unregistered_only,
    applies_to_withholding_agents_only = EXCLUDED.applies_to_withholding_agents_only,
    taxpayer_category = EXCLUDED.taxpayer_category,
    sro_reference = EXCLUDED.sro_reference,
    jurisdiction = EXCLUDED.jurisdiction,
    last_updated = now();

