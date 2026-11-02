-- V19: Store FBR Settings and Resumable Onboarding (UC 14a, Phase 9)

CREATE TABLE IF NOT EXISTS store_fbr_settings (
    id UUID PRIMARY KEY,
    store_id UUID NOT NULL UNIQUE REFERENCES stores (id) ON DELETE CASCADE,
    registration_status VARCHAR(50) NOT NULL DEFAULT 'UNREGISTERED',
    reporting_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    environment VARCHAR(50) NOT NULL DEFAULT 'SANDBOX',
    integration_provider VARCHAR(100) NOT NULL DEFAULT 'DIRECT_FBR',
    business_activity VARCHAR(100),
    sector VARCHAR(100),
    onboarding_status VARCHAR(50) NOT NULL DEFAULT 'NOT_STARTED',
    onboarding_step INTEGER NOT NULL DEFAULT 1,
    assigned_scenario_ids VARCHAR(255) DEFAULT 'SN001',
    seller_province_code VARCHAR(10) NOT NULL DEFAULT 'PB',
    default_sale_type_id VARCHAR(100),
    default_customer_id UUID REFERENCES customers (id) ON DELETE SET NULL,
    config_version INTEGER NOT NULL DEFAULT 1,
    dispatch_generation BIGINT NOT NULL DEFAULT 1,
    last_disable_config_version INTEGER,
    readiness_checks_json TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_store_fbr_settings_store ON store_fbr_settings (store_id);

