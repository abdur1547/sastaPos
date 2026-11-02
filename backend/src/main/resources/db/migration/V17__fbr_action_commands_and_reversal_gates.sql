-- V17: FBR Action Commands, Manual Retry, and Reversal Gates.
-- Implements Phase 7: Lifecycle, Manual Retry & FBR Reversal Gates (UC 14d, UC 14e, UC 5b).

CREATE TABLE IF NOT EXISTS fbr_action_commands (
    id UUID PRIMARY KEY,
    store_id UUID NOT NULL REFERENCES stores (id) ON DELETE CASCADE,
    document_id UUID REFERENCES fbr_documents (id) ON DELETE CASCADE,
    intent_id UUID REFERENCES fbr_reporting_intents (id) ON DELETE SET NULL,
    action VARCHAR(50) NOT NULL,
    expected_state_version INTEGER,
    target_attempt_id UUID,
    target_revision_id UUID,
    payload_json TEXT,
    payload_hash VARCHAR(64),
    reason TEXT,
    evidence_json TEXT,
    actor_id UUID REFERENCES users (id) ON DELETE SET NULL,
    terminal_id VARCHAR(255),
    business_operation_id UUID,
    operation_sequence INTEGER,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    receipt_status VARCHAR(50) NOT NULL DEFAULT 'QUEUED',
    receipt_code VARCHAR(50),
    receipt_message TEXT,
    result_state_version INTEGER,
    result_job_id UUID REFERENCES fbr_submission_jobs (id) ON DELETE SET NULL,
    processed_at TIMESTAMPTZ,
    reservation_id UUID,
    reserved_document_version INTEGER,
    reserved_operation_id UUID,
    reservation_status VARCHAR(50)
);

CREATE INDEX IF NOT EXISTS idx_fbr_action_commands_store
    ON fbr_action_commands (store_id);

CREATE INDEX IF NOT EXISTS idx_fbr_action_commands_doc
    ON fbr_action_commands (document_id);

CREATE INDEX IF NOT EXISTS idx_fbr_action_commands_reservation
    ON fbr_action_commands (reservation_id)
    WHERE reservation_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_fbr_action_commands_created
    ON fbr_action_commands (created_at);

-- Security Isolation: exclude raw command internals from powersync replication role if it exists.
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'powersync_role') THEN
        REVOKE ALL ON fbr_action_commands FROM powersync_role;
    END IF;
END $$;

