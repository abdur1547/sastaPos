-- Global statutory tax categories (store_id NULL, system-wide, visible to every store). Idempotent.
-- Reflects Pakistan Sales Tax Act 1990, Federal Excise Act 2005, and Provincial Sales Tax on Services Acts.

INSERT INTO tax_categories (id, name, code, rate, calculation_type, is_exempt, is_active, store_id, date_created, last_updated)
SELECT gen_random_uuid(), s.name, s.code, s.rate, 'PERCENTAGE', s.is_exempt, true, NULL, now(), now()
FROM (VALUES
    -- Federal Sales Tax (Sales Tax Act 1990)
    ('Standard Sales Tax (GST 18%)',        'GST18',          18.0, false),
    ('Third Schedule MRP Goods (18%)',      'THIRD_SCHED',   18.0, false),
    ('Reduced Sales Tax (8th Sched 10%)',   'EIGHTH_SCHED_10',10.0, false),
    ('Reduced Sales Tax (8th Sched 1%)',    'EIGHTH_SCHED_1',  1.0, false),
    ('Zero Rated (5th Schedule)',           'ZERO_RATED',      0.0, false),
    ('Exempt (6th Schedule)',               'EXEMPT',          0.0, true),
    ('Further Tax (4%)',                    'FURTHER4',        4.0, false),

    -- Federal Excise Duty (Federal Excise Act 2005)
    ('FED Carbonated Beverages (20%)',      'FED_BEV_20',     20.0, false),
    ('FED Juices and Syrups (20%)',         'FED_JUICE_20',   20.0, false),

    -- Provincial Sales Tax on Services
    ('Punjab Sales Tax on Services (16%)',  'PRA_SERVICES_16',16.0, false),
    ('Sindh Sales Tax on Services (15%)',   'SRB_SERVICES_15',15.0, false),
    ('KP Sales Tax on Services (15%)',      'KPRA_SERVICES_15',15.0, false),
    ('Balochistan Sales Tax (15%)',         'BRA_SERVICES_15', 15.0, false),
    ('Islamabad Sales Tax on Services (16%)','ICT_SERVICES_16',16.0, false)
) AS s (name, code, rate, is_exempt)
ON CONFLICT DO NOTHING;
