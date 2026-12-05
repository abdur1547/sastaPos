-- Whether the store is registered with FBR (completed FBR digital invoicing activation).
-- Registration is permanent: pausing/resuming live reporting (store_fbr_settings.reporting_enabled)
-- does not change it. Synced to devices through the stores table so FBR-only UI works offline.
ALTER TABLE stores ADD COLUMN IF NOT EXISTS fbr_registered BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE stores
SET fbr_registered = TRUE
WHERE id IN (SELECT store_id FROM store_fbr_settings WHERE onboarding_status = 'ACTIVATED');
