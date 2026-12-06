-- V4: sales, sale items, payments, customer/vendor ledger and the stock movement journal.

CREATE TABLE sales (
    id                                    uuid          NOT NULL,
    invoice_number                        varchar(255)  NOT NULL,
    sale_type                             varchar(255)  NOT NULL,
    status                                varchar(255)  NOT NULL,
    tax_pricing_mode                      varchar(50)   NOT NULL DEFAULT 'TAX_EXCLUSIVE',
    subtotal                              numeric(18,2) NOT NULL,
    discount_amount                       numeric(18,2) NOT NULL,
    taxable_amount                        numeric(18,2) NOT NULL,
    tax_amount                            numeric(18,2) NOT NULL,
    further_tax_amount                    numeric(18,2) NOT NULL DEFAULT 0.00,
    extra_tax_amount                      numeric(18,2) NOT NULL DEFAULT 0.00,
    fed_amount                            numeric(18,2) NOT NULL DEFAULT 0.00,
    sales_tax_withheld_amount             numeric(18,2) NOT NULL DEFAULT 0.00,
    income_tax_withheld_amount            numeric(18,2) NOT NULL DEFAULT 0.00,
    total_amount                          numeric(18,2) NOT NULL,
    net_payable_amount                    numeric(18,2) DEFAULT 0.00,
    total_paid                            numeric(18,2) NOT NULL,
    remaining                             numeric(18,2) NOT NULL DEFAULT 0,
    currency_code                         varchar(255)  NOT NULL,
    customer_registration_status_snapshot varchar(50)   NOT NULL DEFAULT 'UNREGISTERED',
    customer_strn_snapshot                varchar(255),
    customer_ntn_cnic_snapshot            varchar(255),
    store_registration_status_snapshot    varchar(50)   NOT NULL DEFAULT 'UNREGISTERED',
    store_strn_snapshot                   varchar(255),
    description                           text,
    void_reason                           text,
    voided_at                             timestamptz,
    voided_by                             uuid,
    sold_at                               timestamp     NOT NULL,
    user_id                               uuid,
    customer_id                           uuid,
    store_id                              uuid,
    date_created                          timestamptz   NOT NULL,
    last_updated                          timestamptz   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_sales_customer_ntn_cnic_snapshot_format CHECK (customer_ntn_cnic_snapshot ~ '^([0-9]{7}|[0-9]{13})$'),
    CONSTRAINT chk_sales_customer_strn_snapshot_format CHECK (customer_strn_snapshot ~ '^[0-9]{13}$'),
    CONSTRAINT chk_sales_store_strn_snapshot_format CHECK (store_strn_snapshot ~ '^[0-9]{13}$'),
    FOREIGN KEY (voided_by) REFERENCES users (id),
    FOREIGN KEY (user_id) REFERENCES users (id),
    FOREIGN KEY (customer_id) REFERENCES customers (id),
    FOREIGN KEY (store_id) REFERENCES stores (id)
);

CREATE INDEX idx_sales_store_sold_at ON sales (store_id, sold_at);
CREATE INDEX idx_sales_store_status_sold_at ON sales (store_id, status, sold_at);
CREATE INDEX idx_sales_customer ON sales (customer_id);

-- The sales register is an append-only ledger (docs/use-cases.md 5a, 5b).
-- SaleService already refuses financial edits, but offline clients upload rows straight through
-- POST /api/sync/upload, so the rule is enforced on the table for every write path:
--   * IN_PROGRESS (draft): freely editable.
--   * COMPLETED: only the description may change, plus the one-way transition to VOIDED
--     (status, void_reason, voided_at, voided_by).
--   * VOIDED: read-only.
-- Re-uploading identical values (sync retries) is not a change. SQLSTATE 23000 maps to Spring's
-- DataIntegrityViolationException, so sync rejects just the offending row.
CREATE FUNCTION sales_guard_posted_changes() RETURNS trigger AS $$
DECLARE
    row_xmin xid;
BEGIN
    IF OLD.status = 'IN_PROGRESS' THEN
        RETURN NEW;
    END IF;

    -- A sale is posted once the transaction that completed it commits. The completing transaction
    -- itself may flush the row several times (ORM auto-flush), so its own row versions stay editable.
    SELECT xmin INTO row_xmin FROM sales WHERE id = OLD.id;
    IF row_xmin::text = (txid_current() % 4294967296)::text THEN
        RETURN NEW;
    END IF;

    IF OLD.status = 'VOIDED' AND (
            NEW.status IS DISTINCT FROM OLD.status
            OR NEW.description IS DISTINCT FROM OLD.description
            OR NEW.void_reason IS DISTINCT FROM OLD.void_reason
            OR NEW.voided_at IS DISTINCT FROM OLD.voided_at
            OR NEW.voided_by IS DISTINCT FROM OLD.voided_by) THEN
        RAISE EXCEPTION 'sale % is voided and read-only', OLD.id USING ERRCODE = '23000';
    END IF;

    IF OLD.status = 'COMPLETED' AND NEW.status NOT IN ('COMPLETED', 'VOIDED') THEN
        RAISE EXCEPTION 'completed sale % can only be voided', OLD.id USING ERRCODE = '23000';
    END IF;

    IF OLD.status = 'COMPLETED' AND NEW.status = 'COMPLETED' AND (
            NEW.void_reason IS NOT NULL OR NEW.voided_at IS NOT NULL OR NEW.voided_by IS NOT NULL) THEN
        RAISE EXCEPTION 'void details require voiding sale %', OLD.id USING ERRCODE = '23000';
    END IF;

    IF NEW.invoice_number IS DISTINCT FROM OLD.invoice_number
            OR NEW.sale_type IS DISTINCT FROM OLD.sale_type
            OR NEW.subtotal IS DISTINCT FROM OLD.subtotal
            OR NEW.discount_amount IS DISTINCT FROM OLD.discount_amount
            OR NEW.taxable_amount IS DISTINCT FROM OLD.taxable_amount
            OR NEW.tax_amount IS DISTINCT FROM OLD.tax_amount
            OR NEW.total_amount IS DISTINCT FROM OLD.total_amount
            OR NEW.total_paid IS DISTINCT FROM OLD.total_paid
            OR NEW.remaining IS DISTINCT FROM OLD.remaining
            OR NEW.currency_code IS DISTINCT FROM OLD.currency_code
            OR NEW.sold_at IS DISTINCT FROM OLD.sold_at
            OR NEW.customer_id IS DISTINCT FROM OLD.customer_id
            OR NEW.user_id IS DISTINCT FROM OLD.user_id
            OR NEW.store_id IS DISTINCT FROM OLD.store_id THEN
        RAISE EXCEPTION 'sale % is posted; void it and create a new sale instead', OLD.id
            USING ERRCODE = '23000';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_sales_guard_posted_changes
    BEFORE UPDATE ON sales
    FOR EACH ROW EXECUTE FUNCTION sales_guard_posted_changes();

-- Sale items carry a full statutory tax breakdown snapshot of the line.
CREATE TABLE sale_items (
    id                         uuid          NOT NULL,
    product_name               varchar(255)  NOT NULL,
    sku                        varchar(255),
    pct_code                   varchar(50),
    uo_m                       varchar(100),
    quantity                   numeric(18,2) NOT NULL,
    fbr_quantity               numeric(18,4),
    unit_price                 numeric(18,2) NOT NULL,
    retail_price               numeric(18,2),
    discount_amount            numeric(18,2) NOT NULL DEFAULT 0.00,
    tax_mode                   varchar(50)   NOT NULL DEFAULT 'EXCLUSIVE',
    tax_basis                  varchar(50)   NOT NULL DEFAULT 'TRANSACTION_VALUE',
    tax_classification         varchar(50)   NOT NULL DEFAULT 'STANDARD_RATED',
    sro_schedule_no            varchar(100),
    sro_item_serial_no         varchar(100),
    tax_base                   numeric(18,2),
    taxable_amount             numeric(18,2) NOT NULL,
    tax_rate                   numeric(18,4) NOT NULL,
    sales_tax_rate             numeric(18,4) NOT NULL DEFAULT 0.0000,
    sales_tax_amount           numeric(18,2) NOT NULL DEFAULT 0.00,
    further_tax_rate           numeric(18,4) NOT NULL DEFAULT 0.0000,
    further_tax_amount         numeric(18,2) NOT NULL DEFAULT 0.00,
    extra_tax_rate             numeric(18,4) NOT NULL DEFAULT 0.0000,
    extra_tax_amount           numeric(18,2) NOT NULL DEFAULT 0.00,
    fed_rate                   numeric(18,4) NOT NULL DEFAULT 0.0000,
    fed_amount                 numeric(18,2) NOT NULL DEFAULT 0.00,
    sales_tax_withheld_rate    numeric(18,4) NOT NULL DEFAULT 0.0000,
    sales_tax_withheld_amount  numeric(18,2) NOT NULL DEFAULT 0.00,
    income_tax_withheld_rate   numeric(18,4) NOT NULL DEFAULT 0.0000,
    income_tax_withheld_amount numeric(18,2) NOT NULL DEFAULT 0.00,
    total_tax_amount           numeric(18,2) NOT NULL DEFAULT 0.00,
    tax_details                text,
    line_total                 numeric(18,2) NOT NULL,
    sale_id                    uuid          NOT NULL,
    product_id                 uuid,
    date_created               timestamptz   NOT NULL,
    last_updated               timestamptz   NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (sale_id) REFERENCES sales (id),
    FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE INDEX idx_sale_items_sale ON sale_items (sale_id);
CREATE INDEX idx_sale_items_product ON sale_items (product_id);

-- Payments are either part of a sale or a standalone customer/vendor settlement.
CREATE TABLE payments (
    id               uuid          NOT NULL,
    amount           numeric(18,2) NOT NULL,
    method           varchar(255)  NOT NULL,
    direction        varchar(255)  NOT NULL DEFAULT 'INCOMING',
    reference_number varchar(255),
    description      text,
    voided           boolean       NOT NULL DEFAULT false,
    void_reason      text,
    voided_at        timestamptz,
    voided_by        uuid,
    sale_id          uuid,
    customer_id      uuid,
    vendor_id        uuid,
    store_id         uuid,
    user_id          uuid,
    date_created     timestamptz   NOT NULL,
    last_updated     timestamptz   NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (voided_by) REFERENCES users (id),
    FOREIGN KEY (sale_id) REFERENCES sales (id),
    FOREIGN KEY (customer_id) REFERENCES customers (id),
    FOREIGN KEY (vendor_id) REFERENCES vendors (id),
    FOREIGN KEY (store_id) REFERENCES stores (id),
    FOREIGN KEY (user_id) REFERENCES users (id),
    -- A settlement belongs to exactly one customer or vendor and may go either direction
    -- (e.g. customer refunds or vendor payments).
    CONSTRAINT chk_payment_party CHECK (
        sale_id IS NOT NULL OR (
            ((customer_id IS NOT NULL AND vendor_id IS NULL) OR (customer_id IS NULL AND vendor_id IS NOT NULL))
            AND store_id IS NOT NULL AND user_id IS NOT NULL
            AND direction IN ('INCOMING', 'OUTGOING') AND amount > 0 AND method IN ('CASH', 'BANK')
        )
    )
);

CREATE INDEX idx_payments_sale ON payments (sale_id);
CREATE INDEX idx_payments_customer ON payments (customer_id);
CREATE INDEX idx_payments_vendor ON payments (vendor_id);
CREATE INDEX idx_payments_store ON payments (store_id);

-- Customer / vendor account ledger, with entry reversals.
CREATE TABLE ledger_entries (
    id                   uuid          NOT NULL,
    direction            varchar(255)  NOT NULL,
    amount               numeric(18,2) NOT NULL,
    type                 varchar(255)  NOT NULL,
    reference_number     varchar(255),
    description          text,
    voided               boolean       NOT NULL DEFAULT false,
    void_reason          text,
    voided_at            timestamptz,
    voided_by            uuid,
    customer_id          uuid,
    vendor_id            uuid,
    sale_id              uuid,
    payment_id           uuid,
    reversal_of_entry_id uuid,
    store_id             uuid,
    user_id              uuid,
    date_created         timestamptz   NOT NULL,
    last_updated         timestamptz   NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (voided_by) REFERENCES users (id),
    FOREIGN KEY (customer_id) REFERENCES customers (id),
    FOREIGN KEY (vendor_id) REFERENCES vendors (id),
    FOREIGN KEY (sale_id) REFERENCES sales (id),
    FOREIGN KEY (payment_id) REFERENCES payments (id),
    FOREIGN KEY (reversal_of_entry_id) REFERENCES ledger_entries (id),
    FOREIGN KEY (store_id) REFERENCES stores (id),
    FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_ledger_party CHECK (
        (customer_id IS NOT NULL AND vendor_id IS NULL) OR
        (customer_id IS NULL AND vendor_id IS NOT NULL)
    )
);

CREATE INDEX idx_ledger_entries_customer ON ledger_entries (customer_id);
CREATE INDEX idx_ledger_entries_vendor ON ledger_entries (vendor_id);
CREATE INDEX idx_ledger_entries_reversal_of ON ledger_entries (reversal_of_entry_id);
CREATE UNIQUE INDEX uq_ledger_payment_posting ON ledger_entries (payment_id) WHERE type = 'PAYMENT';

-- Inventory journal with valuation snapshots (docs/use-cases.md 11, 4d, 12).
-- purchase/return ids have no FK yet: those tables do not exist.
CREATE TABLE stock_movements (
    id                      uuid          NOT NULL,
    type                    varchar(255)  NOT NULL,
    reason                  varchar(255),
    description             text          NOT NULL,
    occurred_at             timestamptz   NOT NULL DEFAULT now(),
    quantity                numeric(18,2) NOT NULL,
    quantity_before         numeric(18,2) NOT NULL,
    quantity_after          numeric(18,2) NOT NULL,
    unit_cost               numeric(18,6),
    value_change            numeric(18,2),
    inventory_value_before  numeric(18,2),
    inventory_value_after   numeric(18,2),
    average_cost_before     numeric(18,6),
    average_cost_after      numeric(18,6),
    cost_status             varchar(50)   NOT NULL DEFAULT 'UNKNOWN',
    reversal_of_movement_id uuid,
    product_id              uuid,
    store_id                uuid,
    user_id                 uuid,
    sale_id                 uuid,
    sale_item_id            uuid,
    purchase_id             uuid,
    purchase_item_id        uuid,
    return_id               uuid,
    return_item_id          uuid,
    date_created            timestamptz   NOT NULL,
    last_updated            timestamptz   NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (reversal_of_movement_id) REFERENCES stock_movements (id),
    FOREIGN KEY (product_id) REFERENCES products (id),
    FOREIGN KEY (store_id) REFERENCES stores (id),
    FOREIGN KEY (user_id) REFERENCES users (id),
    FOREIGN KEY (sale_id) REFERENCES sales (id),
    FOREIGN KEY (sale_item_id) REFERENCES sale_items (id)
);

CREATE INDEX idx_stock_movements_sale ON stock_movements (sale_id);
CREATE INDEX idx_stock_movements_occurred_at ON stock_movements (occurred_at);
CREATE INDEX idx_stock_movements_reversal_of ON stock_movements (reversal_of_movement_id);
CREATE INDEX idx_stock_movements_user ON stock_movements (user_id);
CREATE INDEX idx_stock_movements_type ON stock_movements (type);
