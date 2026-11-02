-- V15: FBR reporting intents, canonical documents, outbox jobs, and sync transactions.
-- Implements Phase 5 local fiscal snapshot, outbox, and atomic sync (UC 13, UC 14b).

-- 1. sync_transactions (UC 13 operation receipts)
CREATE TABLE IF NOT EXISTS sync_transactions (
    id UUID PRIMARY KEY,
    store_id UUID NOT NULL REFERENCES stores (id),
    user_id UUID NOT NULL REFERENCES users (id),
    terminal_id varchar(255) NOT NULL,
    sequence_number integer NOT NULL,
    operation_type varchar(50) NOT NULL,
    payload_hash varchar(64) NOT NULL,
    applied_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_sync_transactions_store_terminal_seq UNIQUE (store_id, terminal_id, sequence_number)
);

CREATE INDEX IF NOT EXISTS idx_sync_transactions_store ON sync_transactions (store_id);

-- 2. fbr_reporting_intents (UC 14b, local offline capture, immutable upload)
CREATE TABLE IF NOT EXISTS fbr_reporting_intents (
    id UUID PRIMARY KEY,
    store_id UUID NOT NULL REFERENCES stores (id),
    source_kind varchar(50) NOT NULL,
    sale_id UUID REFERENCES sales (id),
    purchase_id UUID,
    return_id UUID,
    origin_terminal_id varchar(255),
    original_actor_id UUID REFERENCES users (id),
    business_operation_id UUID NOT NULL,
    source_snapshot_json text NOT NULL,
    source_hash varchar(64) NOT NULL,
    snapshot_schema_version integer NOT NULL DEFAULT 1,
    posting_config_json text NOT NULL,
    posting_config_version integer NOT NULL DEFAULT 1,
    posting_dispatch_generation bigint DEFAULT 1,
    eligibility_proposal varchar(50) NOT NULL DEFAULT 'REPORTABLE',
    eligibility_reason text,
    environment varchar(50) NOT NULL DEFAULT 'SANDBOX',
    taxpayer_identity varchar(255) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_fbr_intent_source CHECK (
        (source_kind IN ('SALE', 'SALE_VOID') AND sale_id IS NOT NULL AND purchase_id IS NULL AND return_id IS NULL) OR
        (source_kind IN ('PURCHASE', 'PURCHASE_VOID') AND purchase_id IS NOT NULL AND sale_id IS NULL AND return_id IS NULL) OR
        (source_kind IN ('SALE_RETURN', 'PURCHASE_RETURN') AND return_id IS NOT NULL AND sale_id IS NULL AND purchase_id IS NULL)
    ),
    CONSTRAINT uq_fbr_intent_source UNIQUE (source_kind, sale_id)
);

CREATE INDEX IF NOT EXISTS idx_fbr_intents_store ON fbr_reporting_intents (store_id);
CREATE INDEX IF NOT EXISTS idx_fbr_intents_sale ON fbr_reporting_intents (sale_id);
CREATE INDEX IF NOT EXISTS idx_fbr_intents_operation ON fbr_reporting_intents (business_operation_id);
CREATE INDEX IF NOT EXISTS idx_fbr_intents_source_hash ON fbr_reporting_intents (source_hash);

-- 3. fbr_documents (backend-owned canonical reporting record)
CREATE TABLE IF NOT EXISTS fbr_documents (
    id UUID PRIMARY KEY,
    store_id UUID NOT NULL REFERENCES stores (id),
    intent_id UUID NOT NULL UNIQUE REFERENCES fbr_reporting_intents (id),
    source_kind varchar(50) NOT NULL,
    sale_id UUID REFERENCES sales (id),
    purchase_id UUID,
    return_id UUID,
    original_document_id UUID REFERENCES fbr_documents (id),
    origin_terminal_id varchar(255),
    original_actor_id UUID REFERENCES users (id),
    source_snapshot_json text NOT NULL,
    source_hash varchar(64) NOT NULL,
    snapshot_schema_version integer NOT NULL DEFAULT 1,
    posting_config_json text NOT NULL,
    contract_profile varchar(50) NOT NULL DEFAULT 'FBR_DI_V1_12',
    eligibility varchar(50) NOT NULL,
    environment varchar(50) NOT NULL DEFAULT 'SANDBOX',
    taxpayer_identity varchar(255) NOT NULL,
    state varchar(50) NOT NULL,
    state_version integer NOT NULL DEFAULT 1,
    fbr_invoice_id varchar(255),
    fbr_dated_raw varchar(255),
    accepted_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_fbr_document_source UNIQUE (source_kind, sale_id)
);

CREATE INDEX IF NOT EXISTS idx_fbr_documents_store ON fbr_documents (store_id);
CREATE INDEX IF NOT EXISTS idx_fbr_documents_sale ON fbr_documents (sale_id);
CREATE INDEX IF NOT EXISTS idx_fbr_documents_state ON fbr_documents (state);
CREATE INDEX IF NOT EXISTS idx_fbr_documents_intent ON fbr_documents (intent_id);

-- 4. fbr_submission_jobs (backend outbox queue for dispatch)
CREATE TABLE IF NOT EXISTS fbr_submission_jobs (
    id UUID PRIMARY KEY,
    store_id UUID NOT NULL REFERENCES stores (id),
    document_id UUID NOT NULL REFERENCES fbr_documents (id),
    revision_id UUID,
    trigger varchar(50) NOT NULL DEFAULT 'INITIAL',
    initial_intent_id UUID UNIQUE REFERENCES fbr_reporting_intents (id),
    command_id UUID,
    status varchar(50) NOT NULL DEFAULT 'PENDING',
    expected_state varchar(50) NOT NULL DEFAULT 'READY',
    expected_state_version integer NOT NULL DEFAULT 1,
    dispatch_generation bigint NOT NULL DEFAULT 1,
    worker_id varchar(255),
    claim_token varchar(255),
    heartbeat_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    claimed_at timestamptz,
    finished_at timestamptz,
    blocked_reason text
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_one_active_job_per_doc ON fbr_submission_jobs (document_id)
    WHERE status IN ('PENDING', 'STARTED', 'PAUSED');

CREATE INDEX IF NOT EXISTS idx_fbr_submission_jobs_store_status ON fbr_submission_jobs (store_id, status);
CREATE INDEX IF NOT EXISTS idx_fbr_submission_jobs_created ON fbr_submission_jobs (created_at);

