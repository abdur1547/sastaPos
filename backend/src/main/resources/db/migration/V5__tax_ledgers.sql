-- V5: append-only tax audit subledger (Annexure A, Annexure C, monthly return reconciliation).

CREATE TABLE tax_ledgers (
    id                        uuid          NOT NULL,
    store_id                  uuid          NOT NULL,
    tax_period                varchar(7)    NOT NULL,
    transaction_type          varchar(50)   NOT NULL,
    direction                 varchar(20)   NOT NULL,
    sale_type                 varchar(50),
    document_id               uuid          NOT NULL,
    document_item_id          uuid,
    invoice_number            varchar(255)  NOT NULL,
    pct_code                  varchar(50),
    party_type                varchar(50)   NOT NULL,
    party_id                  uuid,
    party_name                varchar(255),
    party_ntn                 varchar(50),
    party_strn                varchar(50),
    party_cnic                varchar(50),
    party_registration_status varchar(50)   NOT NULL,
    party_province            varchar(10),
    buyer_type                varchar(50),
    tax_type                  varchar(50)   NOT NULL,
    tax_rate                  numeric(18,4) NOT NULL,
    taxable_base              numeric(18,2) NOT NULL,
    tax_amount                numeric(18,2) NOT NULL,
    is_recoverable            boolean       NOT NULL DEFAULT true,
    is_inadmissible           boolean       NOT NULL DEFAULT false,
    inadmissible_reason       text,
    reversal_of_tax_entry_id  uuid,
    occurred_at               timestamptz   NOT NULL,
    date_created              timestamptz   NOT NULL,
    last_updated              timestamptz   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_tax_ledgers_party_ntn_format CHECK (party_ntn ~ '^([0-9]{7}|[0-9]{13})$'),
    CONSTRAINT chk_tax_ledgers_party_strn_format CHECK (party_strn ~ '^[0-9]{13}$'),
    CONSTRAINT chk_tax_ledgers_party_cnic_format CHECK (party_cnic ~ '^[0-9]{13}$'),
    FOREIGN KEY (store_id) REFERENCES stores (id),
    FOREIGN KEY (reversal_of_tax_entry_id) REFERENCES tax_ledgers (id)
);

CREATE INDEX idx_tax_ledgers_period ON tax_ledgers (store_id, tax_period, tax_type, direction);
CREATE INDEX idx_tax_ledgers_store_period_dir ON tax_ledgers (store_id, tax_period, direction);
CREATE INDEX idx_tax_ledgers_document ON tax_ledgers (document_id);
CREATE INDEX idx_tax_ledgers_party ON tax_ledgers (party_id, party_type);
