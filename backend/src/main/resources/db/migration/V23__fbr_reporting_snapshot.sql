-- V23: Snapshot FBR live reporting on every fiscal record (Phase 1).
--
-- Every completed sale writes an fbr_reporting_intents row, reportable or not. The device freezes
-- whether live reporting was on (store registered with FBR AND reporting not paused) into
-- reporting_enabled; the backend only creates and dispatches FBR submission jobs for rows where it
-- was true. Pausing/resuming therefore never needs to rewrite history.

-- 1. Reporting snapshot on the intent (the per-sale record of what FBR would receive).
ALTER TABLE fbr_reporting_intents ADD COLUMN IF NOT EXISTS reporting_enabled BOOLEAN NOT NULL DEFAULT FALSE;

-- Backfill: intents created before this column existed recorded the flag inside posting_config_json.
UPDATE fbr_reporting_intents
SET reporting_enabled = TRUE
WHERE posting_config_json LIKE '%"reportingEnabled":true%';

-- 2. Mirror the live-reporting switch and target environment onto stores, which already syncs to
-- every device (like stores.fbr_registered), so checkout can snapshot them offline.
-- store_fbr_settings stays the source of truth and is the only place they are edited.
ALTER TABLE stores ADD COLUMN IF NOT EXISTS fbr_reporting_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE stores ADD COLUMN IF NOT EXISTS fbr_environment VARCHAR(50) NOT NULL DEFAULT 'SANDBOX';

UPDATE stores s
SET fbr_reporting_enabled = f.reporting_enabled,
    fbr_environment = f.environment
FROM store_fbr_settings f
WHERE f.store_id = s.id;

-- 3. A store that is not registered with FBR has no NTN; its non-reportable records carry no
-- taxpayer identity instead of an invented placeholder.
ALTER TABLE fbr_reporting_intents ALTER COLUMN taxpayer_identity DROP NOT NULL;
ALTER TABLE fbr_documents ALTER COLUMN taxpayer_identity DROP NOT NULL;
