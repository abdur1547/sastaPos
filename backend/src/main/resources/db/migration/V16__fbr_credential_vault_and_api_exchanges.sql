-- V16: FBR Credential Vault (fbr_credential_bindings), Raw API Exchanges (fbr_api_exchanges),
-- and desktop isolation for Phase 6.

-- 1. fbr_credential_bindings (Backend-only encrypted credential store)
CREATE TABLE IF NOT EXISTS fbr_credential_bindings (
    id UUID PRIMARY KEY,
    store_id UUID NOT NULL REFERENCES stores (id) ON DELETE CASCADE,
    taxpayer_identity VARCHAR(255) NOT NULL,
    environment VARCHAR(50) NOT NULL DEFAULT 'SANDBOX',
    secret_reference VARCHAR(255) NOT NULL,
    encrypted_token TEXT NOT NULL,
    key_version INTEGER NOT NULL DEFAULT 1,
    credential_version INTEGER NOT NULL DEFAULT 1,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_fbr_credential_bindings_active
    ON fbr_credential_bindings (store_id, taxpayer_identity, environment)
    WHERE active = true;

CREATE INDEX IF NOT EXISTS idx_fbr_credential_bindings_store
    ON fbr_credential_bindings (store_id);

-- 2. fbr_api_exchanges (Backend-only immutable attempt start and raw response audit)
CREATE TABLE IF NOT EXISTS fbr_api_exchanges (
    id UUID PRIMARY KEY,
    store_id UUID NOT NULL REFERENCES stores (id) ON DELETE CASCADE,
    document_id UUID REFERENCES fbr_documents (id) ON DELETE CASCADE,
    job_id UUID REFERENCES fbr_submission_jobs (id) ON DELETE CASCADE,
    command_id UUID,
    operation_kind VARCHAR(50) NOT NULL DEFAULT 'SUBMIT',
    environment VARCHAR(50) NOT NULL DEFAULT 'SANDBOX',
    taxpayer_identity VARCHAR(255) NOT NULL,
    method VARCHAR(10) NOT NULL DEFAULT 'POST',
    sanitized_url VARCHAR(500) NOT NULL,
    sanitized_request_headers TEXT,
    request_body_text TEXT NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    credential_binding_id UUID REFERENCES fbr_credential_bindings (id) ON DELETE SET NULL,
    credential_version INTEGER NOT NULL DEFAULT 1,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at TIMESTAMPTZ,
    transport_certainty VARCHAR(50),
    http_status INTEGER,
    sanitized_response_headers TEXT,
    response_body_text TEXT,
    transport_error_code VARCHAR(100),
    transport_error_detail TEXT,
    outcome VARCHAR(50),
    fbr_invoice_id VARCHAR(255),
    fbr_dated_raw VARCHAR(255),
    normalized_errors_json TEXT,
    item_results_json TEXT
);

CREATE INDEX IF NOT EXISTS idx_fbr_api_exchanges_store
    ON fbr_api_exchanges (store_id);

CREATE INDEX IF NOT EXISTS idx_fbr_api_exchanges_doc
    ON fbr_api_exchanges (document_id);

CREATE INDEX IF NOT EXISTS idx_fbr_api_exchanges_job
    ON fbr_api_exchanges (job_id);

CREATE INDEX IF NOT EXISTS idx_fbr_api_exchanges_started
    ON fbr_api_exchanges (started_at);

-- 3. Expose actionable diagnostics on canonical documents (replicated safely to desktop SQLite)
ALTER TABLE fbr_documents ADD COLUMN IF NOT EXISTS actionable_error TEXT;

-- 4. Security Isolation: exclude backend credential store, raw exchange audits, and internal jobs
-- from replication role grants if powersync_role exists.
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'powersync_role') THEN
        REVOKE ALL ON fbr_credential_bindings FROM powersync_role;
        REVOKE ALL ON fbr_api_exchanges FROM powersync_role;
        REVOKE ALL ON fbr_submission_jobs FROM powersync_role;
    END IF;
END $$;
