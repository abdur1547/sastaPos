-- V7: FBR Digital Invoicing (DI v1.12): store settings, reporting intents, canonical documents,
-- the submission outbox, the credential vault, raw API exchanges and action commands.

-- Store FBR settings and resumable onboarding (UC 14a). Source of truth for live reporting;
-- stores.fbr_reporting_enabled / fbr_environment mirror it for offline devices.
-- Retail stores default to FBR's retail sandbox scenarios: SN026/27/28 (sale to end consumer by
-- retailers at standard rate, 3rd Schedule and reduced rate) and SN008 (3rd Schedule goods).
CREATE TABLE store_fbr_settings (
    id                          uuid         NOT NULL,
    store_id                    uuid         NOT NULL,
    registration_status         varchar(50)  NOT NULL DEFAULT 'UNREGISTERED',
    reporting_enabled           boolean      NOT NULL DEFAULT false,
    environment                 varchar(50)  NOT NULL DEFAULT 'SANDBOX',
    integration_provider        varchar(100) NOT NULL DEFAULT 'DIRECT_FBR',
    business_activity           varchar(100),
    sector                      varchar(100),
    onboarding_status           varchar(50)  NOT NULL DEFAULT 'NOT_STARTED',
    onboarding_step             integer      NOT NULL DEFAULT 1,
    assigned_scenario_ids       varchar(255) DEFAULT 'SN026,SN027,SN028,SN008',
    seller_province_code        varchar(10)  NOT NULL DEFAULT 'PB',
    default_sale_type_id        varchar(100),
    default_customer_id         uuid,
    config_version              integer      NOT NULL DEFAULT 1,
    dispatch_generation         bigint       NOT NULL DEFAULT 1,
    last_disable_config_version integer,
    readiness_checks_json       text,
    created_at                  timestamptz  NOT NULL DEFAULT now(),
    updated_at                  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    UNIQUE (store_id),
    FOREIGN KEY (store_id) REFERENCES stores (id) ON DELETE CASCADE,
    FOREIGN KEY (default_customer_id) REFERENCES customers (id) ON DELETE SET NULL
);

CREATE INDEX idx_store_fbr_settings_store ON store_fbr_settings (store_id);

-- Reporting intents (UC 14b): captured offline on the device, uploaded immutably. Every completed
-- sale writes one, reportable or not. The device freezes whether live reporting was on (store
-- registered with FBR AND reporting not paused) into reporting_enabled; the backend only creates
-- and dispatches submission jobs where it was true, so pausing/resuming never rewrites history.
-- A store not registered with FBR has no NTN, so taxpayer_identity is optional.
CREATE TABLE fbr_reporting_intents (
    id                          uuid         NOT NULL,
    store_id                    uuid         NOT NULL,
    source_kind                 varchar(50)  NOT NULL,
    sale_id                     uuid,
    purchase_id                 uuid,
    return_id                   uuid,
    origin_terminal_id          varchar(255),
    original_actor_id           uuid,
    business_operation_id       uuid         NOT NULL,
    source_snapshot_json        text         NOT NULL,
    source_hash                 varchar(64)  NOT NULL,
    snapshot_schema_version     integer      NOT NULL DEFAULT 1,
    posting_config_json         text         NOT NULL,
    posting_config_version      integer      NOT NULL DEFAULT 1,
    posting_dispatch_generation bigint       DEFAULT 1,
    eligibility_proposal        varchar(50)  NOT NULL DEFAULT 'REPORTABLE',
    eligibility_reason          text,
    reporting_enabled           boolean      NOT NULL DEFAULT false,
    environment                 varchar(50)  NOT NULL DEFAULT 'SANDBOX',
    taxpayer_identity           varchar(255),
    created_at                  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT chk_fbr_reporting_intents_taxpayer_identity_format CHECK (taxpayer_identity ~ '^([0-9]{7}|[0-9]{13})$'),
    FOREIGN KEY (store_id) REFERENCES stores (id),
    FOREIGN KEY (sale_id) REFERENCES sales (id),
    FOREIGN KEY (original_actor_id) REFERENCES users (id),
    CONSTRAINT chk_fbr_intent_source CHECK (
        (source_kind IN ('SALE', 'SALE_VOID') AND sale_id IS NOT NULL AND purchase_id IS NULL AND return_id IS NULL) OR
        (source_kind IN ('PURCHASE', 'PURCHASE_VOID') AND purchase_id IS NOT NULL AND sale_id IS NULL AND return_id IS NULL) OR
        (source_kind IN ('SALE_RETURN', 'PURCHASE_RETURN') AND return_id IS NOT NULL AND sale_id IS NULL AND purchase_id IS NULL)
    ),
    CONSTRAINT uq_fbr_intent_source UNIQUE (source_kind, sale_id)
);

CREATE INDEX idx_fbr_intents_store ON fbr_reporting_intents (store_id);
CREATE INDEX idx_fbr_intents_sale ON fbr_reporting_intents (sale_id);
CREATE INDEX idx_fbr_intents_operation ON fbr_reporting_intents (business_operation_id);
CREATE INDEX idx_fbr_intents_source_hash ON fbr_reporting_intents (source_hash);

-- Backend-owned canonical reporting record. actionable_error is replicated to devices.
CREATE TABLE fbr_documents (
    id                      uuid         NOT NULL,
    store_id                uuid         NOT NULL,
    intent_id               uuid         NOT NULL,
    source_kind             varchar(50)  NOT NULL,
    sale_id                 uuid,
    purchase_id             uuid,
    return_id               uuid,
    original_document_id    uuid,
    origin_terminal_id      varchar(255),
    original_actor_id       uuid,
    source_snapshot_json    text         NOT NULL,
    source_hash             varchar(64)  NOT NULL,
    snapshot_schema_version integer      NOT NULL DEFAULT 1,
    posting_config_json     text         NOT NULL,
    contract_profile        varchar(50)  NOT NULL DEFAULT 'FBR_DI_V1_12',
    eligibility             varchar(50)  NOT NULL,
    environment             varchar(50)  NOT NULL DEFAULT 'SANDBOX',
    taxpayer_identity       varchar(255),
    state                   varchar(50)  NOT NULL,
    state_version           integer      NOT NULL DEFAULT 1,
    fbr_invoice_id          varchar(255),
    fbr_dated_raw           varchar(255),
    accepted_at             timestamptz,
    actionable_error        text,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT chk_fbr_documents_taxpayer_identity_format CHECK (taxpayer_identity ~ '^([0-9]{7}|[0-9]{13})$'),
    UNIQUE (intent_id),
    FOREIGN KEY (store_id) REFERENCES stores (id),
    FOREIGN KEY (intent_id) REFERENCES fbr_reporting_intents (id),
    FOREIGN KEY (sale_id) REFERENCES sales (id),
    FOREIGN KEY (original_document_id) REFERENCES fbr_documents (id),
    FOREIGN KEY (original_actor_id) REFERENCES users (id),
    CONSTRAINT uq_fbr_document_source UNIQUE (source_kind, sale_id)
);

CREATE INDEX idx_fbr_documents_store ON fbr_documents (store_id);
CREATE INDEX idx_fbr_documents_sale ON fbr_documents (sale_id);
CREATE INDEX idx_fbr_documents_state ON fbr_documents (state);
CREATE INDEX idx_fbr_documents_intent ON fbr_documents (intent_id);

-- Backend outbox queue for dispatch: at most one active job per document.
CREATE TABLE fbr_submission_jobs (
    id                     uuid         NOT NULL,
    store_id               uuid         NOT NULL,
    document_id            uuid         NOT NULL,
    revision_id            uuid,
    trigger                varchar(50)  NOT NULL DEFAULT 'INITIAL',
    initial_intent_id      uuid,
    command_id             uuid,
    status                 varchar(50)  NOT NULL DEFAULT 'PENDING',
    expected_state         varchar(50)  NOT NULL DEFAULT 'READY',
    expected_state_version integer      NOT NULL DEFAULT 1,
    dispatch_generation    bigint       NOT NULL DEFAULT 1,
    worker_id              varchar(255),
    claim_token            varchar(255),
    heartbeat_at           timestamptz,
    created_at             timestamptz  NOT NULL DEFAULT now(),
    claimed_at             timestamptz,
    finished_at            timestamptz,
    blocked_reason         text,
    PRIMARY KEY (id),
    UNIQUE (initial_intent_id),
    FOREIGN KEY (store_id) REFERENCES stores (id),
    FOREIGN KEY (document_id) REFERENCES fbr_documents (id),
    FOREIGN KEY (initial_intent_id) REFERENCES fbr_reporting_intents (id)
);

CREATE UNIQUE INDEX idx_one_active_job_per_doc ON fbr_submission_jobs (document_id)
    WHERE status IN ('PENDING', 'STARTED', 'PAUSED');
CREATE INDEX idx_fbr_submission_jobs_store_status ON fbr_submission_jobs (store_id, status);
CREATE INDEX idx_fbr_submission_jobs_created ON fbr_submission_jobs (created_at);

-- Backend-only encrypted credential store.
CREATE TABLE fbr_credential_bindings (
    id                 uuid         NOT NULL,
    store_id           uuid         NOT NULL,
    taxpayer_identity  varchar(255) NOT NULL,
    environment        varchar(50)  NOT NULL DEFAULT 'SANDBOX',
    secret_reference   varchar(255) NOT NULL,
    encrypted_token    text         NOT NULL,
    key_version        integer      NOT NULL DEFAULT 1,
    credential_version integer      NOT NULL DEFAULT 1,
    active             boolean      NOT NULL DEFAULT true,
    expires_at         timestamptz,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT chk_fbr_credential_bindings_taxpayer_identity_format CHECK (taxpayer_identity ~ '^([0-9]{7}|[0-9]{13})$'),
    FOREIGN KEY (store_id) REFERENCES stores (id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX uq_fbr_credential_bindings_active
    ON fbr_credential_bindings (store_id, taxpayer_identity, environment)
    WHERE active = true;
CREATE INDEX idx_fbr_credential_bindings_store ON fbr_credential_bindings (store_id);

-- Backend-only immutable record of every FBR API attempt and its raw response.
CREATE TABLE fbr_api_exchanges (
    id                         uuid         NOT NULL,
    store_id                   uuid         NOT NULL,
    document_id                uuid,
    job_id                     uuid,
    command_id                 uuid,
    operation_kind             varchar(50)  NOT NULL DEFAULT 'SUBMIT',
    environment                varchar(50)  NOT NULL DEFAULT 'SANDBOX',
    taxpayer_identity          varchar(255) NOT NULL,
    method                     varchar(10)  NOT NULL DEFAULT 'POST',
    sanitized_url              varchar(500) NOT NULL,
    sanitized_request_headers  text,
    request_body_text          text         NOT NULL,
    request_hash               varchar(64)  NOT NULL,
    credential_binding_id      uuid,
    credential_version         integer      NOT NULL DEFAULT 1,
    started_at                 timestamptz  NOT NULL DEFAULT now(),
    finished_at                timestamptz,
    transport_certainty        varchar(50),
    http_status                integer,
    sanitized_response_headers text,
    response_body_text         text,
    transport_error_code       varchar(100),
    transport_error_detail     text,
    outcome                    varchar(50),
    fbr_invoice_id             varchar(255),
    fbr_dated_raw              varchar(255),
    normalized_errors_json     text,
    item_results_json          text,
    PRIMARY KEY (id),
    CONSTRAINT chk_fbr_api_exchanges_taxpayer_identity_format CHECK (taxpayer_identity ~ '^([0-9]{7}|[0-9]{13})$'),
    FOREIGN KEY (store_id) REFERENCES stores (id) ON DELETE CASCADE,
    FOREIGN KEY (document_id) REFERENCES fbr_documents (id) ON DELETE CASCADE,
    FOREIGN KEY (job_id) REFERENCES fbr_submission_jobs (id) ON DELETE CASCADE,
    FOREIGN KEY (credential_binding_id) REFERENCES fbr_credential_bindings (id) ON DELETE SET NULL
);

CREATE INDEX idx_fbr_api_exchanges_store ON fbr_api_exchanges (store_id);
CREATE INDEX idx_fbr_api_exchanges_doc ON fbr_api_exchanges (document_id);
CREATE INDEX idx_fbr_api_exchanges_job ON fbr_api_exchanges (job_id);
CREATE INDEX idx_fbr_api_exchanges_started ON fbr_api_exchanges (started_at);

-- Action commands: lifecycle, manual retry and reversal gates (UC 14d, UC 14e, UC 5b).
CREATE TABLE fbr_action_commands (
    id                        uuid         NOT NULL,
    store_id                  uuid         NOT NULL,
    document_id               uuid,
    intent_id                 uuid,
    action                    varchar(50)  NOT NULL,
    expected_state_version    integer,
    target_attempt_id         uuid,
    target_revision_id        uuid,
    payload_json              text,
    payload_hash              varchar(64),
    reason                    text,
    evidence_json             text,
    actor_id                  uuid,
    terminal_id               varchar(255),
    business_operation_id     uuid,
    operation_sequence        integer,
    created_at                timestamptz  NOT NULL DEFAULT now(),
    receipt_status            varchar(50)  NOT NULL DEFAULT 'QUEUED',
    receipt_code              varchar(50),
    receipt_message           text,
    result_state_version      integer,
    result_job_id             uuid,
    processed_at              timestamptz,
    reservation_id            uuid,
    reserved_document_version integer,
    reserved_operation_id     uuid,
    reservation_status        varchar(50),
    PRIMARY KEY (id),
    FOREIGN KEY (store_id) REFERENCES stores (id) ON DELETE CASCADE,
    FOREIGN KEY (document_id) REFERENCES fbr_documents (id) ON DELETE CASCADE,
    FOREIGN KEY (intent_id) REFERENCES fbr_reporting_intents (id) ON DELETE SET NULL,
    FOREIGN KEY (actor_id) REFERENCES users (id) ON DELETE SET NULL,
    FOREIGN KEY (result_job_id) REFERENCES fbr_submission_jobs (id) ON DELETE SET NULL
);

CREATE INDEX idx_fbr_action_commands_store ON fbr_action_commands (store_id);
CREATE INDEX idx_fbr_action_commands_doc ON fbr_action_commands (document_id);
CREATE INDEX idx_fbr_action_commands_reservation ON fbr_action_commands (reservation_id)
    WHERE reservation_id IS NOT NULL;
CREATE INDEX idx_fbr_action_commands_created ON fbr_action_commands (created_at);

-- Keep the credential store, raw exchanges, internal jobs and command internals away from the
-- PowerSync replication role (created by powersync/postgres-init.sh, absent in tests).
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'powersync_role') THEN
        REVOKE ALL ON fbr_credential_bindings FROM powersync_role;
        REVOKE ALL ON fbr_api_exchanges FROM powersync_role;
        REVOKE ALL ON fbr_submission_jobs FROM powersync_role;
        REVOKE ALL ON fbr_action_commands FROM powersync_role;
    END IF;
END $$;
