-- V1: stores, their settings, users, password reset tokens and the POS identity.
-- Table/column names match Hibernate's physical naming strategy (snake_case), which
-- ddl-auto: validate compares against. Creation order ensures every FK target exists.

CREATE TABLE business_settings (
    id                   uuid         NOT NULL,
    invoice_prefix       varchar(255) NOT NULL,
    invoice_number_start integer      NOT NULL,
    next_invoice_number  integer      NOT NULL,
    receipt_footer       text         NOT NULL,
    date_created         timestamptz  NOT NULL,
    last_updated         timestamptz  NOT NULL,
    PRIMARY KEY (id)
);

-- A store may or may not be registered with FBR, so the NTN is optional (UNIQUE allows many NULLs).
-- Tax IDs are stored as digits only, the form FBR DI takes: NTN is 7 digits or a 13-digit CNIC
-- (individuals), STRN and CNIC are 13 digits. The same rules apply to every tax-ID column.
-- fbr_registered: completed FBR digital invoicing activation; permanent, pausing reporting does not
-- change it. fbr_reporting_enabled / fbr_environment mirror store_fbr_settings (the source of truth,
-- and the only place they are edited) so devices can snapshot them offline at checkout.
CREATE TABLE stores (
    id                            uuid         NOT NULL,
    name                          varchar(255) NOT NULL,
    ntn                           varchar(255),
    strn                          varchar(255),
    address                       text,
    currency_code                 varchar(255) NOT NULL,
    timezone                      varchar(255) NOT NULL,
    status                        varchar(255) NOT NULL,
    sales_tax_registration_status varchar(50)  NOT NULL DEFAULT 'UNREGISTERED',
    taxpayer_category             varchar(50)  NOT NULL DEFAULT 'INDIVIDUAL',
    seller_province_code          varchar(10)  NOT NULL DEFAULT 'PB',
    is_withholding_agent          boolean      NOT NULL DEFAULT false,
    fbr_registered                boolean      NOT NULL DEFAULT false,
    fbr_reporting_enabled         boolean      NOT NULL DEFAULT false,
    fbr_environment               varchar(50)  NOT NULL DEFAULT 'SANDBOX',
    store_settings_id             uuid         NOT NULL,
    date_created                  timestamptz  NOT NULL,
    last_updated                  timestamptz  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_stores_ntn_format CHECK (ntn ~ '^([0-9]{7}|[0-9]{13})$'),
    CONSTRAINT chk_stores_strn_format CHECK (strn ~ '^[0-9]{13}$'),
    CONSTRAINT chk_stores_registered_strn CHECK (sales_tax_registration_status <> 'REGISTERED' OR strn IS NOT NULL),
    UNIQUE (ntn),
    UNIQUE (store_settings_id),
    FOREIGN KEY (store_settings_id) REFERENCES business_settings (id)
);

CREATE INDEX idx_stores_strn ON stores (strn);

CREATE TABLE users (
    id            uuid         NOT NULL,
    name          varchar(255) NOT NULL,
    email         varchar(255) NOT NULL,
    password_hash text         NOT NULL,
    role          varchar(255) NOT NULL,
    status        varchar(255) NOT NULL,
    last_login_at timestamp,
    store_id      uuid,
    date_created  timestamptz  NOT NULL,
    last_updated  timestamptz  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE (email),
    FOREIGN KEY (store_id) REFERENCES stores (id)
);

CREATE TABLE password_reset_tokens (
    id           uuid        NOT NULL,
    user_id      uuid        NOT NULL,
    token_hash   text        NOT NULL,
    expires_at   timestamptz NOT NULL,
    used         boolean     NOT NULL,
    revoked      boolean     NOT NULL,
    date_created timestamptz NOT NULL,
    PRIMARY KEY (id),
    UNIQUE (token_hash),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

-- POS-level (not store-level) identity required by FBR digital invoicing. Single global row,
-- readable by any authenticated user and synced read-only to every device for offline use.
-- The FBR security token is deliberately NOT stored here; it stays local to each device.
CREATE TABLE pos_info (
    id                  uuid         NOT NULL,
    pos_id              varchar(255),
    pos_name            varchar(255),
    registration_number varchar(255),
    software_name       varchar(255),
    software_version    varchar(255),
    vendor_name         varchar(255),
    vendor_ntn          varchar(255),
    is_active           boolean      NOT NULL DEFAULT true,
    date_created        timestamptz  NOT NULL,
    last_updated        timestamptz  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_pos_info_vendor_ntn_format CHECK (vendor_ntn ~ '^([0-9]{7}|[0-9]{13})$')
);

-- Enforce a single global row.
CREATE UNIQUE INDEX uq_pos_info_singleton ON pos_info ((true));

-- Vendor/FBR registration values are provisioned out of band (UPDATE pos_info ...); nothing is invented here.
INSERT INTO pos_info (id, pos_name, software_name, is_active, date_created, last_updated)
VALUES (gen_random_uuid(), 'Sasta POS', 'Sasta POS', true, now(), now());
