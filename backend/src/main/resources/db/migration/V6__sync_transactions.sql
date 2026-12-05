-- V6: sync operation receipts (UC 13): one row per applied device operation, so retries are idempotent.

CREATE TABLE sync_transactions (
    id              uuid         NOT NULL,
    store_id        uuid         NOT NULL,
    user_id         uuid         NOT NULL,
    terminal_id     varchar(255) NOT NULL,
    sequence_number integer      NOT NULL,
    operation_type  varchar(50)  NOT NULL,
    payload_hash    varchar(64)  NOT NULL,
    applied_at      timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    FOREIGN KEY (store_id) REFERENCES stores (id),
    FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uq_sync_transactions_store_terminal_seq UNIQUE (store_id, terminal_id, sequence_number)
);

CREATE INDEX idx_sync_transactions_store ON sync_transactions (store_id);
