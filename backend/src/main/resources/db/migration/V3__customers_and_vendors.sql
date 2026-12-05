-- V3: customers and vendors with their taxpayer profiles.

CREATE TABLE customers (
    id                            uuid          NOT NULL,
    name                          varchar(255)  NOT NULL,
    phone_number                  varchar(255),
    ntn                           varchar(255),
    strn                          varchar(255),
    cnic                          varchar(50),
    address                       text,
    account_balance               numeric(18,2) NOT NULL DEFAULT 0,
    status                        varchar(255)  NOT NULL,
    sales_tax_registration_status varchar(50)   NOT NULL DEFAULT 'UNREGISTERED',
    buyer_type                    varchar(50)   NOT NULL DEFAULT 'BUSINESS',
    is_withholding_agent          boolean       NOT NULL DEFAULT false,
    atl_status                    varchar(20)   NOT NULL DEFAULT 'ACTIVE',
    province_code                 varchar(10)   NOT NULL DEFAULT 'PB',
    store_id                      uuid          NOT NULL,
    date_created                  timestamptz   NOT NULL,
    last_updated                  timestamptz   NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (store_id) REFERENCES stores (id)
);

-- name is unique per store (case-insensitive); phone number is unique across all stores.
CREATE UNIQUE INDEX uq_customers_store_name ON customers (store_id, lower(name));
CREATE UNIQUE INDEX uq_customers_phone_number ON customers (phone_number) WHERE phone_number IS NOT NULL;
CREATE INDEX idx_customers_strn ON customers (strn);
CREATE INDEX idx_customers_cnic ON customers (cnic);

CREATE TABLE vendors (
    id                            uuid          NOT NULL,
    name                          varchar(255)  NOT NULL,
    phone_number                  varchar(255),
    ntn                           varchar(255),
    strn                          varchar(255),
    address                       text,
    account_balance               numeric(18,2) NOT NULL DEFAULT 0.00,
    status                        varchar(255)  NOT NULL DEFAULT 'ACTIVE',
    sales_tax_registration_status varchar(255)  NOT NULL DEFAULT 'UNREGISTERED',
    vendor_type                   varchar(50)   NOT NULL DEFAULT 'DISTRIBUTOR',
    is_withholding_agent          boolean       NOT NULL DEFAULT false,
    atl_status                    varchar(20)   NOT NULL DEFAULT 'ACTIVE',
    province_code                 varchar(10)   NOT NULL DEFAULT 'PB',
    store_id                      uuid          NOT NULL,
    date_created                  timestamptz   NOT NULL,
    last_updated                  timestamptz   NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (store_id) REFERENCES stores (id)
);

CREATE UNIQUE INDEX uq_vendors_store_name ON vendors (store_id, lower(name));
CREATE UNIQUE INDEX uq_vendors_phone_number ON vendors (phone_number) WHERE phone_number IS NOT NULL;
CREATE INDEX idx_vendors_store ON vendors (store_id);
CREATE INDEX idx_vendors_strn ON vendors (strn);
