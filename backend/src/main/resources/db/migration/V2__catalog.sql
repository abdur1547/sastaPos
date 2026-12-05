-- V2: product catalog: units of measure, tax categories, statutory tax rules, products.

-- Units of measure are FBR's Digital Invoicing UOM list and nothing else (seeded in V8).
-- fbr_uom_description is sent to FBR as "uoM" and is case-sensitive.
CREATE TABLE units_of_measures (
    id                  uuid         NOT NULL,
    name                varchar(255) NOT NULL,
    code                varchar(255) NOT NULL,
    allows_fraction     boolean      NOT NULL,
    is_active           boolean      NOT NULL,
    fbr_uom_code        varchar(20),
    fbr_uom_description varchar(100),
    date_created        timestamptz  NOT NULL,
    last_updated        timestamptz  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE (name),
    UNIQUE (code)
);

CREATE INDEX idx_uom_fbr_code ON units_of_measures (fbr_uom_code);

-- Tax categories are a single global catalog shared by every store.
CREATE TABLE tax_categories (
    id               uuid         NOT NULL,
    name             varchar(255) NOT NULL,
    code             varchar(255) NOT NULL,
    rate             float8       NOT NULL,
    calculation_type varchar(255) NOT NULL,
    tax_type         varchar(50)  NOT NULL DEFAULT 'SALES_TAX',
    scope            varchar(50)  NOT NULL DEFAULT 'FEDERAL_FBR',
    is_exempt        boolean      NOT NULL,
    is_active        boolean      NOT NULL,
    effective_from   date,
    effective_to     date,
    date_created     timestamptz  NOT NULL,
    last_updated     timestamptz  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE (name),
    UNIQUE (code)
);

-- Versioned statutory tax rules (Sales Tax Act 1990, Income Tax Ordinance 2001).
CREATE TABLE tax_rules (
    id                                 uuid          NOT NULL,
    code                               varchar(100)  NOT NULL,
    name                               varchar(255)  NOT NULL,
    tax_type                           varchar(50)   NOT NULL,
    rate                               numeric(18,4) NOT NULL,
    calculation_basis                  varchar(50)   NOT NULL DEFAULT 'VALUE',
    applies_to_unregistered_only       boolean       NOT NULL DEFAULT false,
    applies_to_withholding_agents_only boolean       NOT NULL DEFAULT false,
    taxpayer_category                  varchar(50)   NOT NULL DEFAULT 'ALL',
    effective_from                     date          NOT NULL,
    effective_to                       date,
    sro_reference                      varchar(255),
    jurisdiction                       varchar(50)   NOT NULL DEFAULT 'FEDERAL_FBR',
    is_default                         boolean       NOT NULL DEFAULT false,
    date_created                       timestamptz   NOT NULL,
    last_updated                       timestamptz   NOT NULL,
    PRIMARY KEY (id),
    UNIQUE (code)
);

CREATE INDEX idx_tax_rules_code ON tax_rules (code);
CREATE INDEX idx_tax_rules_effective ON tax_rules (effective_from, effective_to);

-- Each product has exactly one sales tax treatment (tax_classification); shelf prices include tax.
-- sales_tax_rate (percent, e.g. 10.0000) is used only by REDUCED_RATED goods; other treatments
-- have a fixed rate. sro_item_serial_no is FBR's sroItemSerialNo within the SRO / schedule.
CREATE TABLE products (
    id                   uuid          NOT NULL,
    name                 varchar(255)  NOT NULL,
    sku                  varchar(255),
    barcode              varchar(255),
    pct_code             varchar(255)  NOT NULL,
    description          text,
    unit_price           numeric(18,2) NOT NULL,
    retail_price         numeric(18,2),
    stock_quantity       numeric(18,2) NOT NULL,
    average_cost         numeric(18,6),
    inventory_value      numeric(18,2),
    cost_status          varchar(50)   NOT NULL DEFAULT 'UNKNOWN',
    status               varchar(255)  NOT NULL,
    tax_basis            varchar(50)   NOT NULL DEFAULT 'TRANSACTION_VALUE',
    tax_classification   varchar(50)   NOT NULL DEFAULT 'STANDARD_RATED',
    sales_tax_rate       numeric(18,4),
    sro_schedule_no      varchar(100),
    sro_item_serial_no   varchar(100),
    fed_applicable       boolean       NOT NULL DEFAULT false,
    fed_rate             numeric(18,4) NOT NULL DEFAULT 0.0000,
    fed_calculation_type varchar(50)   NOT NULL DEFAULT 'PERCENTAGE_OF_VALUE',
    units_of_measure_id  uuid          NOT NULL,
    store_id             uuid,
    date_created         timestamptz   NOT NULL,
    last_updated         timestamptz   NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (units_of_measure_id) REFERENCES units_of_measures (id),
    FOREIGN KEY (store_id) REFERENCES stores (id)
);

-- sku / pctCode / barcode are unique per store (case-insensitive); sku and barcode are optional.
CREATE UNIQUE INDEX uq_products_store_sku ON products (store_id, lower(sku)) WHERE sku IS NOT NULL;
CREATE UNIQUE INDEX uq_products_store_pct_code ON products (store_id, lower(pct_code));
CREATE UNIQUE INDEX uq_products_store_barcode ON products (store_id, lower(barcode)) WHERE barcode IS NOT NULL;
CREATE INDEX idx_products_tax_basis ON products (tax_basis);

-- Product <-> tax category links (kept, currently unused by the tax engine). PowerSync needs a
-- single-column id per synced row: it is the pair encoded as ["productId","taxCategoryId"], the
-- same value the desktop app generates locally, so rows created on either side converge on one id.
CREATE TABLE product_tax_categories (
    id              text NOT NULL,
    product_id      uuid NOT NULL,
    tax_category_id uuid NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_product_tax_categories_pair UNIQUE (product_id, tax_category_id),
    FOREIGN KEY (product_id) REFERENCES products (id),
    FOREIGN KEY (tax_category_id) REFERENCES tax_categories (id)
);

-- JPA's many-to-many inserts only know the two foreign keys.
CREATE FUNCTION product_tax_categories_set_id() RETURNS trigger AS $$
BEGIN
    IF NEW.id IS NULL THEN
        NEW.id := '["' || NEW.product_id::text || '","' || NEW.tax_category_id::text || '"]';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_product_tax_categories_set_id
    BEFORE INSERT ON product_tax_categories
    FOR EACH ROW EXECUTE FUNCTION product_tax_categories_set_id();
