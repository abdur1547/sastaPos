-- Baseline singleton row for pos_info.
-- Required by FBR Digital Invoicing integration and synced read-only to all POS clients. Idempotent.

CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_info_singleton ON pos_info ((true));

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pos_info) THEN
        INSERT INTO pos_info (
            id, pos_name, software_name, software_version, vendor_name, vendor_ntn,
            registration_number, is_active, date_created, last_updated
        )
        VALUES (
            gen_random_uuid(),
            'Sasta POS Wholesale Edition',
            'Sasta POS',
            '1.0.0',
            'Sasta POS (Pvt.) Ltd',
            '7654321-0',
            'PRAL-SP-2026-001',
            true,
            now(),
            now()
        );
    ELSE
        UPDATE pos_info
        SET software_name = 'Sasta POS',
            software_version = '1.0.0',
            pos_name = 'Sasta POS Wholesale Edition',
            vendor_name = 'Sasta POS (Pvt.) Ltd',
            vendor_ntn = '7654321-0',
            registration_number = 'PRAL-SP-2026-001',
            last_updated = now();
    END IF;
END $$;
