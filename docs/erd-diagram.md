# SastaPOS Database Entity-Relationship Diagram (ERD) & Schema Specification

> **Database:** PostgreSQL 18 | **Total Tables:** 26 | **Foreign Key Relationships:** 62 | **Schema Status:** Live & Fully Migrated (V1 through V19 Flyway Migrations)

This document provides the complete Entity-Relationship Diagram (ERD), domain architecture, and comprehensive data dictionary for the SastaPOS database. It reflects the live PostgreSQL schema and its corresponding Spring Boot JPA entities.

### Visual Assets
- **Vector Diagram (SVG):** [erd-diagram.svg](./erd-diagram.svg) *(Crisp vector graphic scalable to any zoom)*
- **High-Resolution Image (PNG):** [erd-diagram.png](./erd-diagram.png) *(6800 x 5600 px rendering)*
- **Interactive Viewer (HTML):** [erd-diagram.html](./erd-diagram.html) *(Pan & zoom, search, table highlight in browser)*

---

## 1. Architectural Domain Overview

The SastaPOS database is partitioned into seven cohesive architectural domains designed to support multi-tenant retail operations, hybrid offline POS synchronization, financial subledgers, and Pakistan Federal Board of Revenue (FBR) Digital Invoicing compliance:

```mermaid
flowchart TD
    subgraph DOM1["1. Core Store & Identity"]
        BS[business_settings]
        ST[stores]
        US[users]
        PRT[password_reset_tokens]
    end

    subgraph DOM2["2. Catalog & Inventory"]
        UOM[units_of_measures]
        PR[products]
        TC[tax_categories]
        PTC[product_tax_categories]
        SM[stock_movements]
    end

    subgraph DOM3["3. Parties & CRM"]
        CU[customers]
        VE[vendors]
    end

    subgraph DOM4["4. Sales & POS Checkout"]
        SA[sales]
        SI[sale_items]
        PA[payments]
        PI[pos_info]
    end

    subgraph DOM5["5. Financial & Tax Ledgers"]
        LE[ledger_entries]
        TL[tax_ledgers]
        TR[tax_rules]
    end

    subgraph DOM6["6. Offline Synchronization"]
        STX[sync_transactions]
    end

    subgraph DOM7["7. FBR Digital Invoicing & Fiscal Reporting"]
        SFS[store_fbr_settings]
        FCB[fbr_credential_bindings]
        FRI[fbr_reporting_intents]
        FBD[fbr_documents]
        FSJ[fbr_submission_jobs]
        FAE[fbr_api_exchanges]
        FAC[fbr_action_commands]
    end

    ST --> US
    ST --> BS
    ST --> PR
    ST --> CU
    ST --> VE
    ST --> SA
    ST --> LE
    ST --> TL
    ST --> SFS

    PR --> SI
    PR --> SM
    UOM --> PR

    SA --> SI
    SA --> PA
    SA --> LE
    SA --> FRI
    SA --> FBD

    CU --> SA
    CU --> PA
    CU --> LE

    VE --> PA
    VE --> LE

    FRI --> FBD
    FBD --> FSJ
    FSJ --> FAE
    FBD --> FAC
    FCB --> FAE
```

---

## 2. Complete Database Entity-Relationship Diagram

The complete ERD contains all 26 database tables, all columns with their PostgreSQL data types, primary keys (`PK`), and foreign key constraints (`FK`):

```mermaid
erDiagram
    stores ||--o{ customers : "store_id"
    users ||--o{ fbr_action_commands : "actor_id"
    fbr_documents ||--o{ fbr_action_commands : "document_id"
    fbr_reporting_intents ||--o{ fbr_action_commands : "intent_id"
    fbr_submission_jobs ||--o{ fbr_action_commands : "result_job_id"
    stores ||--o{ fbr_action_commands : "store_id"
    fbr_credential_bindings ||--o{ fbr_api_exchanges : "credential_binding_id"
    fbr_documents ||--o{ fbr_api_exchanges : "document_id"
    fbr_submission_jobs ||--o{ fbr_api_exchanges : "job_id"
    stores ||--o{ fbr_api_exchanges : "store_id"
    stores ||--o{ fbr_credential_bindings : "store_id"
    fbr_reporting_intents ||--|| fbr_documents : "fbr_doc"
    users ||--o{ fbr_documents : "original_actor_id"
    fbr_documents |o--o{ fbr_documents : "original_document_id"
    sales ||--o{ fbr_documents : "sale_id"
    stores ||--o{ fbr_documents : "store_id"
    users ||--o{ fbr_reporting_intents : "original_actor_id"
    sales ||--o{ fbr_reporting_intents : "sale_id"
    stores ||--o{ fbr_reporting_intents : "store_id"
    fbr_documents ||--o{ fbr_submission_jobs : "document_id"
    fbr_reporting_intents ||--o{ fbr_submission_jobs : "initial_intent_id"
    stores ||--o{ fbr_submission_jobs : "store_id"
    customers ||--o{ ledger_entries : "customer_id"
    payments ||--o{ ledger_entries : "payment_id"
    ledger_entries |o--o{ ledger_entries : "reversal_of_entry_id"
    sales ||--o{ ledger_entries : "sale_id"
    stores ||--o{ ledger_entries : "store_id"
    users ||--o{ ledger_entries : "user_id"
    vendors ||--o{ ledger_entries : "vendor_id"
    users ||--o{ ledger_entries : "voided_by"
    users ||--o{ password_reset_tokens : "user_id"
    customers ||--o{ payments : "customer_id"
    sales ||--o{ payments : "sale_id"
    stores ||--o{ payments : "store_id"
    users ||--o{ payments : "user_id"
    vendors ||--o{ payments : "vendor_id"
    users ||--o{ payments : "voided_by"
    products ||--o{ product_tax_categories : "product_id"
    tax_categories ||--o{ product_tax_categories : "tax_category_id"
    stores ||--o{ products : "store_id"
    units_of_measures ||--o{ products : "units_of_measure_id"
    products ||--o{ sale_items : "product_id"
    sales ||--|{ sale_items : "line_items"
    customers ||--o{ sales : "customer_id"
    stores ||--o{ sales : "store_id"
    users ||--o{ sales : "user_id"
    users ||--o{ sales : "voided_by"
    products ||--o{ stock_movements : "product_id"
    sales ||--o{ stock_movements : "sale_id"
    sale_items ||--o{ stock_movements : "sale_item_id"
    stores ||--o{ stock_movements : "store_id"
    users ||--o{ stock_movements : "user_id"
    customers ||--o{ store_fbr_settings : "default_customer_id"
    stores ||--|| store_fbr_settings : "fbr_settings"
    business_settings ||--|| stores : "configures"
    stores ||--o{ sync_transactions : "store_id"
    users ||--o{ sync_transactions : "user_id"
    stores ||--o{ tax_categories : "store_id"
    stores ||--o{ tax_ledgers : "store_id"
    units_of_measures |o--o{ units_of_measures : "base_unit_id"
    stores ||--o{ users : "store_id"
    stores ||--o{ vendors : "store_id"
    business_settings {
        uuid id PK
        timestamptz date_created
        integer invoice_number_start
        varchar_255 invoice_prefix
        timestamptz last_updated
        integer next_invoice_number
        text receipt_footer
    }
    customers {
        uuid id PK
        numeric_18_2 account_balance
        text address
        varchar_255 atl_status
        varchar_255 buyer_type
        varchar_255 cnic
        timestamptz date_created
        boolean is_withholding_agent
        timestamptz last_updated
        varchar_255 name
        varchar_255 ntn
        varchar_255 phone_number
        varchar_10 province_code
        varchar_255 sales_tax_registration_status
        varchar_255 status
        varchar_255 strn
        uuid store_id FK
    }
    fbr_action_commands {
        uuid id PK
        varchar_50 action
        uuid business_operation_id
        timestamptz created_at
        text evidence_json
        integer expected_state_version
        integer operation_sequence
        varchar_64 payload_hash
        text payload_json
        timestamptz processed_at
        text reason
        varchar_50 receipt_code
        text receipt_message
        varchar_50 receipt_status
        uuid reservation_id
        varchar_50 reservation_status
        integer reserved_document_version
        uuid reserved_operation_id
        integer result_state_version
        uuid target_attempt_id
        uuid target_revision_id
        varchar_255 terminal_id
        uuid actor_id FK
        uuid document_id FK
        uuid intent_id FK
        uuid result_job_id FK
        uuid store_id FK
    }
    fbr_api_exchanges {
        uuid id PK
        uuid command_id
        integer credential_version
        varchar_50 environment
        varchar_255 fbr_dated_raw
        varchar_255 fbr_invoice_id
        timestamptz finished_at
        integer http_status
        text item_results_json
        varchar_10 method
        text normalized_errors_json
        varchar_50 operation_kind
        varchar_50 outcome
        text request_body_text
        varchar_64 request_hash
        text response_body_text
        text sanitized_request_headers
        text sanitized_response_headers
        varchar_500 sanitized_url
        timestamptz started_at
        varchar_255 taxpayer_identity
        varchar_50 transport_certainty
        varchar_100 transport_error_code
        text transport_error_detail
        uuid credential_binding_id FK
        uuid document_id FK
        uuid job_id FK
        uuid store_id FK
    }
    fbr_credential_bindings {
        uuid id PK
        boolean active
        timestamptz created_at
        integer credential_version
        text encrypted_token
        varchar_50 environment
        timestamptz expires_at
        integer key_version
        varchar_255 secret_reference
        varchar_255 taxpayer_identity
        timestamptz updated_at
        uuid store_id FK
    }
    fbr_documents {
        uuid id PK
        timestamptz accepted_at
        text actionable_error
        varchar_50 contract_profile
        timestamptz created_at
        varchar_50 eligibility
        varchar_50 environment
        varchar_255 fbr_dated_raw
        varchar_255 fbr_invoice_id
        varchar_255 origin_terminal_id
        text posting_config_json
        uuid purchase_id
        uuid return_id
        integer snapshot_schema_version
        varchar_64 source_hash
        varchar_50 source_kind
        text source_snapshot_json
        varchar_50 state
        integer state_version
        varchar_255 taxpayer_identity
        timestamptz updated_at
        uuid intent_id FK
        uuid original_actor_id FK
        uuid original_document_id FK
        uuid sale_id FK
        uuid store_id FK
    }
    fbr_reporting_intents {
        uuid id PK
        uuid business_operation_id
        timestamptz created_at
        varchar_50 eligibility_proposal
        text eligibility_reason
        varchar_50 environment
        varchar_255 origin_terminal_id
        text posting_config_json
        integer posting_config_version
        bigint posting_dispatch_generation
        uuid purchase_id
        uuid return_id
        integer snapshot_schema_version
        varchar_64 source_hash
        varchar_50 source_kind
        text source_snapshot_json
        varchar_255 taxpayer_identity
        uuid original_actor_id FK
        uuid sale_id FK
        uuid store_id FK
    }
    fbr_submission_jobs {
        uuid id PK
        text blocked_reason
        varchar_255 claim_token
        timestamptz claimed_at
        uuid command_id
        timestamptz created_at
        bigint dispatch_generation
        varchar_50 expected_state
        integer expected_state_version
        timestamptz finished_at
        timestamptz heartbeat_at
        uuid revision_id
        varchar_50 status
        varchar_50 trigger
        varchar_255 worker_id
        uuid document_id FK
        uuid initial_intent_id FK
        uuid store_id FK
    }
    ledger_entries {
        uuid id PK
        numeric_18_2 amount
        timestamptz date_created
        text description
        varchar_255 direction
        timestamptz last_updated
        varchar_255 reference_number
        varchar_255 type
        text void_reason
        boolean voided
        timestamptz voided_at
        uuid customer_id FK
        uuid payment_id FK
        uuid reversal_of_entry_id FK
        uuid sale_id FK
        uuid store_id FK
        uuid user_id FK
        uuid vendor_id FK
        uuid voided_by FK
    }
    password_reset_tokens {
        uuid id PK
        timestamptz date_created
        timestamptz expires_at
        boolean revoked
        text token_hash
        boolean used
        uuid user_id FK
    }
    payments {
        uuid id PK
        numeric_18_2 amount
        timestamptz date_created
        text description
        varchar_255 direction
        timestamptz last_updated
        varchar_255 method
        varchar_255 reference_number
        text void_reason
        boolean voided
        timestamptz voided_at
        uuid customer_id FK
        uuid sale_id FK
        uuid store_id FK
        uuid user_id FK
        uuid vendor_id FK
        uuid voided_by FK
    }
    pos_info {
        uuid id PK
        timestamptz date_created
        boolean is_active
        timestamptz last_updated
        varchar_255 pos_id
        varchar_255 pos_name
        varchar_255 registration_number
        varchar_255 software_name
        varchar_255 software_version
        varchar_255 vendor_name
        varchar_255 vendor_ntn
    }
    product_tax_categories {
        text id PK
        uuid product_id FK
        uuid tax_category_id FK
    }
    products {
        uuid id PK
        numeric_18_6 average_cost
        varchar_255 barcode
        varchar_255 cost_status
        timestamptz date_created
        text description
        boolean fed_applicable
        varchar_255 fed_calculation_type
        numeric_18_4 fed_rate
        numeric_18_2 inventory_value
        timestamptz last_updated
        varchar_255 name
        varchar_255 pct_code
        numeric_18_2 retail_price
        varchar_255 sku
        varchar_100 sro_schedule_no
        varchar_255 status
        numeric_18_2 stock_quantity
        varchar_255 tax_basis
        varchar_255 tax_classification
        numeric_18_2 unit_price
        uuid store_id FK
        uuid units_of_measure_id FK
    }
    sale_items {
        uuid id PK
        timestamptz date_created
        numeric_18_2 discount_amount
        numeric_18_2 extra_tax_amount
        numeric_18_4 extra_tax_rate
        numeric_18_4 fbr_quantity
        numeric_18_2 fed_amount
        numeric_18_4 fed_rate
        numeric_18_2 further_tax_amount
        numeric_18_4 further_tax_rate
        numeric_18_2 income_tax_withheld_amount
        numeric_18_4 income_tax_withheld_rate
        timestamptz last_updated
        numeric_18_2 line_total
        varchar_50 pct_code
        varchar_255 product_name
        numeric_18_2 quantity
        numeric_18_2 retail_price
        numeric_18_2 sales_tax_amount
        numeric_18_4 sales_tax_rate
        numeric_18_2 sales_tax_withheld_amount
        numeric_18_4 sales_tax_withheld_rate
        varchar_255 sku
        varchar_100 sro_schedule_no
        numeric_18_2 tax_base
        varchar_50 tax_basis
        varchar_50 tax_classification
        text tax_details
        varchar_50 tax_mode
        numeric_18_4 tax_rate
        numeric_18_2 taxable_amount
        numeric_18_2 total_tax_amount
        numeric_18_2 unit_price
        varchar_100 uo_m
        uuid product_id FK
        uuid sale_id FK
    }
    sales {
        uuid id PK
        varchar_255 currency_code
        varchar_255 customer_ntn_cnic_snapshot
        varchar_50 customer_registration_status_snapshot
        varchar_255 customer_strn_snapshot
        timestamptz date_created
        text description
        numeric_18_2 discount_amount
        numeric_18_2 extra_tax_amount
        numeric_18_2 fed_amount
        numeric_18_2 further_tax_amount
        numeric_18_2 income_tax_withheld_amount
        varchar_255 invoice_number
        timestamptz last_updated
        numeric_18_2 net_payable_amount
        numeric_18_2 remaining
        varchar_255 sale_type
        numeric_18_2 sales_tax_withheld_amount
        timestamp sold_at
        varchar_255 status
        varchar_50 store_registration_status_snapshot
        varchar_255 store_strn_snapshot
        numeric_18_2 subtotal
        numeric_18_2 tax_amount
        varchar_50 tax_pricing_mode
        numeric_18_2 taxable_amount
        numeric_18_2 total_amount
        numeric_18_2 total_paid
        text void_reason
        timestamptz voided_at
        uuid customer_id FK
        uuid store_id FK
        uuid user_id FK
        uuid voided_by FK
    }
    stock_movements {
        uuid id PK
        numeric_18_6 average_cost_after
        numeric_18_6 average_cost_before
        varchar_255 cost_status
        timestamptz date_created
        text description
        numeric_18_2 inventory_value_after
        numeric_18_2 inventory_value_before
        timestamptz last_updated
        timestamptz occurred_at
        uuid purchase_id
        uuid purchase_item_id
        numeric_18_2 quantity
        numeric_18_2 quantity_after
        numeric_18_2 quantity_before
        varchar_255 reason
        uuid return_id
        uuid return_item_id
        uuid reversal_of_movement_id
        varchar_255 type
        numeric_18_6 unit_cost
        numeric_18_2 value_change
        uuid product_id FK
        uuid sale_id FK
        uuid sale_item_id FK
        uuid store_id FK
        uuid user_id FK
    }
    store_fbr_settings {
        uuid id PK
        varchar_255 assigned_scenario_ids
        varchar_100 business_activity
        integer config_version
        timestamptz created_at
        varchar_100 default_sale_type_id
        bigint dispatch_generation
        varchar_50 environment
        varchar_100 integration_provider
        integer last_disable_config_version
        varchar_50 onboarding_status
        integer onboarding_step
        text readiness_checks_json
        varchar_50 registration_status
        boolean reporting_enabled
        varchar_100 sector
        varchar_10 seller_province_code
        timestamptz updated_at
        uuid default_customer_id FK
        uuid store_id FK
    }
    stores {
        uuid id PK
        text address
        varchar_255 currency_code
        timestamptz date_created
        boolean is_withholding_agent
        timestamptz last_updated
        varchar_255 name
        varchar_255 ntn
        varchar_255 sales_tax_registration_status
        varchar_10 seller_province_code
        varchar_255 status
        varchar_255 strn
        varchar_255 taxpayer_category
        varchar_255 timezone
        uuid store_settings_id FK
    }
    sync_transactions {
        uuid id PK
        timestamptz applied_at
        varchar_50 operation_type
        varchar_64 payload_hash
        integer sequence_number
        varchar_255 terminal_id
        uuid store_id FK
        uuid user_id FK
    }
    tax_categories {
        uuid id PK
        varchar_255 calculation_type
        varchar_255 code
        timestamptz date_created
        date effective_from
        date effective_to
        boolean is_active
        boolean is_exempt
        timestamptz last_updated
        varchar_255 name
        float8 rate
        varchar_50 scope
        varchar_50 tax_type
        uuid store_id FK
    }
    tax_ledgers {
        uuid id PK
        varchar_50 buyer_type
        timestamptz date_created
        varchar_20 direction
        uuid document_id
        uuid document_item_id
        text inadmissible_reason
        varchar_255 invoice_number
        boolean is_inadmissible
        boolean is_recoverable
        timestamptz last_updated
        timestamptz occurred_at
        varchar_50 party_cnic
        uuid party_id
        varchar_255 party_name
        varchar_50 party_ntn
        varchar_10 party_province
        varchar_50 party_registration_status
        varchar_50 party_strn
        varchar_50 party_type
        varchar_50 pct_code
        uuid reversal_of_tax_entry_id
        varchar_50 sale_type
        numeric_18_2 tax_amount
        varchar_7 tax_period
        numeric_18_4 tax_rate
        varchar_50 tax_type
        numeric_18_2 taxable_base
        varchar_50 transaction_type
        uuid store_id FK
    }
    tax_rules {
        uuid id PK
        boolean applies_to_unregistered_only
        boolean applies_to_withholding_agents_only
        varchar_50 calculation_basis
        varchar_100 code
        timestamptz date_created
        date effective_from
        date effective_to
        boolean is_default
        varchar_50 jurisdiction
        timestamptz last_updated
        varchar_255 name
        numeric_18_4 rate
        varchar_255 sro_reference
        varchar_50 tax_type
        varchar_50 taxpayer_category
    }
    units_of_measures {
        uuid id PK
        boolean allows_fraction
        varchar_255 code
        numeric_18_6 conversion_factor
        timestamptz date_created
        varchar_20 fbr_uom_code
        varchar_100 fbr_uom_description
        boolean is_active
        boolean is_fbr_standard
        timestamptz last_updated
        varchar_255 name
        uuid base_unit_id FK
    }
    users {
        uuid id PK
        timestamptz date_created
        varchar_255 email
        timestamp last_login_at
        timestamptz last_updated
        varchar_255 name
        text password_hash
        varchar_255 role
        varchar_255 status
        uuid store_id FK
    }
    vendors {
        uuid id PK
        numeric_18_2 account_balance
        text address
        varchar_255 atl_status
        timestamptz date_created
        boolean is_withholding_agent
        timestamptz last_updated
        varchar_255 name
        varchar_255 ntn
        varchar_255 phone_number
        varchar_10 province_code
        varchar_255 sales_tax_registration_status
        varchar_255 status
        varchar_255 strn
        varchar_255 vendor_type
        uuid store_id FK
    }
```

---

## 3. Comprehensive Data Dictionary by Domain

### Core Identity & Store Hierarchy

#### `stores`
**Description:** Central multi-tenant store entity representing a physical or legal retail establishment. Encapsulates business tax registration status (STRN/NTN), taxpayer category, provincial jurisdiction, and store-level settings.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.store.Store`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/store/Store.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `address` | `text` | YES | - | - |  |
| `currency_code` | `varchar(255)` | **NO** | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `is_withholding_agent` | `boolean` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `name` | `varchar(255)` | **NO** | - | - |  |
| `ntn` | `varchar(255)` | **NO** | - | - |  |
| `sales_tax_registration_status` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `seller_province_code` | `varchar(10)` | **NO** | - | - |  |
| `status` | `varchar(255)` | **NO** | - | - | Operational row status (ACTIVE / INACTIVE) |
| `strn` | `varchar(255)` | YES | - | - |  |
| `taxpayer_category` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `timezone` | `varchar(255)` | **NO** | - | - |  |
| `store_settings_id` | `uuid` | **NO** | - | `FK -> business_settings(id)` | Foreign key referencing `store_settings` |

**Outgoing Foreign Keys:**
- `store_settings_id` &rarr; [`business_settings(id)`](#business_settings)

**Domain Invariants & Business Logic:**
- Every store has a unique NTN.
- Stores with `sales_tax_registration_status = 'REGISTERED'` must supply a valid Sales Tax Registration Number (STRN).
- `taxpayer_category` governs Section 8B 90% input tax restriction and customer Section 153 WHT rates.
- All operational data (sales, customers, vendors, products, ledgers) is isolated per store.

---

#### `business_settings`
**Description:** Store configuration store controlling invoice prefixes, starting invoice sequences, next sequential numbers, and custom receipt footer texts.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.business_setting.BusinessSetting`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/business_setting/BusinessSetting.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `invoice_number_start` | `integer` | **NO** | - | - |  |
| `invoice_prefix` | `varchar(255)` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `next_invoice_number` | `integer` | **NO** | - | - |  |
| `receipt_footer` | `text` | **NO** | - | - |  |

**Domain Invariants & Business Logic:**
- Linked 1-to-1 with a store via `stores.store_settings_id`.
- Maintains sequential invoice generation logic.

---

#### `users`
**Description:** User accounts and authentication records for store personnel, cashiers, owners, and system administrators. Role-based access control with store binding.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.user.User`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/user/User.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `email` | `varchar(255)` | **NO** | - | - |  |
| `last_login_at` | `timestamp` | YES | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `name` | `varchar(255)` | **NO** | - | - |  |
| `password_hash` | `text` | **NO** | - | - |  |
| `role` | `varchar(255)` | **NO** | - | - |  |
| `status` | `varchar(255)` | **NO** | - | - | Operational row status (ACTIVE / INACTIVE) |
| `store_id` | `uuid` | YES | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- Emails are globally unique across the platform.
- Roles include `OWNER`, `CASHIER`, and `GLOBAL_ADMIN`.
- `store_id` may be null prior to initial store onboarding.

---

#### `password_reset_tokens`
**Description:** Short-lived cryptographically secure tokens generated for self-service or administrator password reset flows.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.auth.PasswordResetToken`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/auth/PasswordResetToken.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `expires_at` | `timestamptz` | **NO** | - | - |  |
| `revoked` | `boolean` | **NO** | - | - |  |
| `token_hash` | `text` | **NO** | - | - |  |
| `used` | `boolean` | **NO** | - | - |  |
| `user_id` | `uuid` | **NO** | - | `FK -> users(id)` | Foreign key referencing `user` |

**Outgoing Foreign Keys:**
- `user_id` &rarr; [`users(id)`](#users)

**Domain Invariants & Business Logic:**
- Tied to a specific `users(id)`.
- Single-use with timestamp-based expiration.

---

### Catalog & Inventory Management

#### `products`
**Description:** Master catalog of goods and services stocked or sold by the store. Implements statutory Pakistan Customs Tariff (PCT) codes, dual tax bases, retail pricing (3rd Schedule), and moving weighted-average costing.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.product.Product`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/product/Product.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `average_cost` | `numeric(18,6)` | YES | - | - |  |
| `barcode` | `varchar(255)` | YES | - | - |  |
| `cost_status` | `varchar(255)` | **NO** | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `description` | `text` | YES | - | - |  |
| `fed_applicable` | `boolean` | **NO** | - | - |  |
| `fed_calculation_type` | `varchar(255)` | **NO** | - | - |  |
| `fed_rate` | `numeric(18,4)` | **NO** | - | - |  |
| `inventory_value` | `numeric(18,2)` | YES | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `name` | `varchar(255)` | **NO** | - | - |  |
| `pct_code` | `varchar(255)` | **NO** | - | - | Pakistan Customs Tariff / Harmonized System code (8 digits) |
| `retail_price` | `numeric(18,2)` | YES | - | - |  |
| `sku` | `varchar(255)` | YES | - | - |  |
| `sro_schedule_no` | `varchar(100)` | YES | - | - |  |
| `status` | `varchar(255)` | **NO** | - | - | Operational row status (ACTIVE / INACTIVE) |
| `stock_quantity` | `numeric(18,2)` | **NO** | - | - |  |
| `tax_basis` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `tax_classification` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `unit_price` | `numeric(18,2)` | **NO** | - | - |  |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |
| `units_of_measure_id` | `uuid` | **NO** | - | `FK -> units_of_measures(id)` | Foreign key referencing `units_of_measure` |

**Outgoing Foreign Keys:**
- `store_id` &rarr; [`stores(id)`](#stores)
- `units_of_measure_id` &rarr; [`units_of_measures(id)`](#units_of_measures)

**Domain Invariants & Business Logic:**
- Must link to a statutory unit of measure (`units_of_measures`).
- PCT code is mandatory for FBR Digital Invoicing integration.
- Third Schedule items require `tax_basis = 'RETAIL_PRICE'` and mandatory printed `retail_price` (sales tax calculated on MRP rather than discounted wholesale price).
- `average_cost` and `inventory_value` are updated dynamically via FIFO/moving weighted-average stock movements.

---

#### `units_of_measures`
**Description:** System-wide statutory and commercial units of measurement (e.g. Pieces, Kilogram, Liter, Carton). Features self-referential tree structure for bulk packaging conversions.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasure`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/units_of_measure/UnitsOfMeasure.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `allows_fraction` | `boolean` | **NO** | - | - |  |
| `code` | `varchar(255)` | **NO** | - | - |  |
| `conversion_factor` | `numeric(18,6)` | **NO** | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `fbr_uom_code` | `varchar(20)` | YES | - | - |  |
| `fbr_uom_description` | `varchar(100)` | YES | - | - |  |
| `is_active` | `boolean` | **NO** | - | - |  |
| `is_fbr_standard` | `boolean` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `name` | `varchar(255)` | **NO** | - | - |  |
| `base_unit_id` | `uuid` | YES | - | `FK -> units_of_measures(id)` | Foreign key referencing `base_unit` |

**Outgoing Foreign Keys:**
- `base_unit_id` &rarr; [`units_of_measures(id)`](#units_of_measures)

**Domain Invariants & Business Logic:**
- Global reference table accessible to all stores.
- Stores official PRAL/FBR UOM codes (e.g., U1000069 for Pieces, U1000013 for KG).
- `base_unit_id` allows packaging units (e.g., 24-piece Carton) to resolve to standard statutory base units via `conversion_factor`.

---

#### `tax_categories`
**Description:** Store-scoped tax category definitions (e.g. Standard GST 18%, Reduced 1%, Exempt, Zero-Rated) establishing tax rates and calculation scopes.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.tax_category.TaxCategory`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/tax_category/TaxCategory.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `calculation_type` | `varchar(255)` | **NO** | - | - |  |
| `code` | `varchar(255)` | **NO** | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `effective_from` | `date` | YES | - | - |  |
| `effective_to` | `date` | YES | - | - |  |
| `is_active` | `boolean` | **NO** | - | - |  |
| `is_exempt` | `boolean` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `name` | `varchar(255)` | **NO** | - | - |  |
| `rate` | `float8` | **NO** | - | - |  |
| `scope` | `varchar(50)` | **NO** | - | - |  |
| `tax_type` | `varchar(50)` | **NO** | - | - | Statutory tax parameter or rate |
| `store_id` | `uuid` | YES | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- Scoped to `stores(id)`.
- Defines percentage rates, exempt flags, and effective validity dates.

---

#### `product_tax_categories`
**Description:** Junction table implementing many-to-many relationships between catalog products and applicable tax categories.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.product.ProductTaxCategory`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/product/ProductTaxCategory.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `text` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `product_id` | `uuid` | **NO** | - | `FK -> products(id)` | Foreign key referencing `product` |
| `tax_category_id` | `uuid` | **NO** | - | `FK -> tax_categories(id)` | Foreign key referencing `tax_category` |

**Outgoing Foreign Keys:**
- `product_id` &rarr; [`products(id)`](#products)
- `tax_category_id` &rarr; [`tax_categories(id)`](#tax_categories)

**Domain Invariants & Business Logic:**
- Composite uniqueness on `(product_id, tax_category_id)`.

---

#### `stock_movements`
**Description:** Immutable inventory journal recording every physical addition, sale deduction, return, stocktake adjustment, and audit reversal with cost valuation tracking.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.stock_movement.StockMovement`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/stock_movement/StockMovement.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `average_cost_after` | `numeric(18,6)` | YES | - | - |  |
| `average_cost_before` | `numeric(18,6)` | YES | - | - |  |
| `cost_status` | `varchar(255)` | **NO** | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `description` | `text` | **NO** | - | - |  |
| `inventory_value_after` | `numeric(18,2)` | YES | - | - |  |
| `inventory_value_before` | `numeric(18,2)` | YES | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `occurred_at` | `timestamptz` | **NO** | - | - |  |
| `purchase_id` | `uuid` | YES | - | - | Foreign key referencing `purchase` |
| `purchase_item_id` | `uuid` | YES | - | - | Foreign key referencing `purchase_item` |
| `quantity` | `numeric(18,2)` | **NO** | - | - |  |
| `quantity_after` | `numeric(18,2)` | **NO** | - | - |  |
| `quantity_before` | `numeric(18,2)` | **NO** | - | - |  |
| `reason` | `varchar(255)` | YES | - | - |  |
| `return_id` | `uuid` | YES | - | - | Foreign key referencing `return` |
| `return_item_id` | `uuid` | YES | - | - | Foreign key referencing `return_item` |
| `reversal_of_movement_id` | `uuid` | YES | - | - | Foreign key referencing `reversal_of_movement` |
| `type` | `varchar(255)` | **NO** | - | - |  |
| `unit_cost` | `numeric(18,6)` | YES | - | - |  |
| `value_change` | `numeric(18,2)` | YES | - | - |  |
| `product_id` | `uuid` | **NO** | - | `FK -> products(id)` | Foreign key referencing `product` |
| `sale_id` | `uuid` | YES | - | `FK -> sales(id)` | Foreign key referencing `sale` |
| `sale_item_id` | `uuid` | YES | - | `FK -> sale_items(id)` | Foreign key referencing `sale_item` |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |
| `user_id` | `uuid` | YES | - | `FK -> users(id)` | Foreign key referencing `user` |

**Outgoing Foreign Keys:**
- `product_id` &rarr; [`products(id)`](#products)
- `sale_id` &rarr; [`sales(id)`](#sales)
- `sale_item_id` &rarr; [`sale_items(id)`](#sale_items)
- `store_id` &rarr; [`stores(id)`](#stores)
- `user_id` &rarr; [`users(id)`](#users)

**Domain Invariants & Business Logic:**
- Append-only audit trail; existing entries are never edited in place.
- Tracks running balances: `quantity_before`, `quantity`, `quantity_after`.
- Monitors carrying value changes: `inventory_value_before`, `value_change`, `inventory_value_after`.
- Reversals reference the target movement via `reversal_of_movement_id`.

---

### Parties (CRM & Supplier Management)

#### `customers`
**Description:** Commercial business customers and individual retail consumers. Tracks fiscal identifiers (NTN, STRN, CNIC), sales tax registration, ATL status, and accounts receivable balance.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.customer.Customer`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/customer/Customer.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `account_balance` | `numeric(18,2)` | **NO** | - | - | Running ledger balance: sum(DEBIT) - sum(CREDIT) |
| `address` | `text` | YES | - | - |  |
| `atl_status` | `varchar(255)` | **NO** | - | - |  |
| `buyer_type` | `varchar(255)` | **NO** | - | - |  |
| `cnic` | `varchar(255)` | YES | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `is_withholding_agent` | `boolean` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `name` | `varchar(255)` | **NO** | - | - |  |
| `ntn` | `varchar(255)` | YES | - | - |  |
| `phone_number` | `varchar(255)` | YES | - | - |  |
| `province_code` | `varchar(10)` | **NO** | - | - |  |
| `sales_tax_registration_status` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `status` | `varchar(255)` | **NO** | - | - | Operational row status (ACTIVE / INACTIVE) |
| `strn` | `varchar(255)` | YES | - | - |  |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- `buyer_type` (`BUSINESS` vs `END_CONSUMER`) dictates whether sales tax invoices require complete NTN/CNIC and buyer province.
- Supplies to unregistered customers incur Further Tax under Section 3(1A).
- `account_balance` is computed as `sum(DEBIT) - sum(CREDIT)` across all ledger entries.

---

#### `vendors`
**Description:** Suppliers, distributors, and manufacturers supplying goods to the store. Maintains tax registration status, ATL compliance, and accounts payable balance.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.vendor.Vendor`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/vendor/Vendor.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `account_balance` | `numeric(18,2)` | **NO** | - | - | Running ledger balance: sum(DEBIT) - sum(CREDIT) |
| `address` | `text` | YES | - | - |  |
| `atl_status` | `varchar(255)` | **NO** | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `is_withholding_agent` | `boolean` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `name` | `varchar(255)` | **NO** | - | - |  |
| `ntn` | `varchar(255)` | YES | - | - |  |
| `phone_number` | `varchar(255)` | YES | - | - |  |
| `province_code` | `varchar(10)` | **NO** | - | - |  |
| `sales_tax_registration_status` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `status` | `varchar(255)` | **NO** | - | - | Operational row status (ACTIVE / INACTIVE) |
| `strn` | `varchar(255)` | YES | - | - |  |
| `vendor_type` | `varchar(255)` | **NO** | - | - |  |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- `is_withholding_agent` flag indicates whether the vendor requires statutory income tax withholding under Section 153.
- Vendor balance is never automatically netted against customer balance for the same party.

---

### Sales & POS Checkout

#### `sales`
**Description:** Master header for sales transactions and fiscal invoices. Captures gross, discount, statutory tax totals, net payable, payments received, cashier identity, and void states.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.sale.Sale`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/sale/Sale.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `currency_code` | `varchar(255)` | **NO** | - | - |  |
| `customer_ntn_cnic_snapshot` | `varchar(255)` | YES | - | - |  |
| `customer_registration_status_snapshot` | `varchar(50)` | **NO** | - | - |  |
| `customer_strn_snapshot` | `varchar(255)` | YES | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `description` | `text` | YES | - | - |  |
| `discount_amount` | `numeric(18,2)` | **NO** | - | - |  |
| `extra_tax_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `fed_amount` | `numeric(18,2)` | **NO** | - | - |  |
| `further_tax_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `income_tax_withheld_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `invoice_number` | `varchar(255)` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `net_payable_amount` | `numeric(18,2)` | YES | - | - |  |
| `remaining` | `numeric(18,2)` | **NO** | - | - |  |
| `sale_type` | `varchar(255)` | **NO** | - | - |  |
| `sales_tax_withheld_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `sold_at` | `timestamp` | **NO** | - | - |  |
| `status` | `varchar(255)` | **NO** | - | - | Operational row status (ACTIVE / INACTIVE) |
| `store_registration_status_snapshot` | `varchar(50)` | **NO** | - | - |  |
| `store_strn_snapshot` | `varchar(255)` | YES | - | - |  |
| `subtotal` | `numeric(18,2)` | **NO** | - | - |  |
| `tax_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `tax_pricing_mode` | `varchar(50)` | **NO** | - | - | Statutory tax parameter or rate |
| `taxable_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `total_amount` | `numeric(18,2)` | **NO** | - | - |  |
| `total_paid` | `numeric(18,2)` | **NO** | - | - |  |
| `void_reason` | `text` | YES | - | - | Audit tracking for voided / reversed transactions |
| `voided_at` | `timestamptz` | YES | - | - | Audit tracking for voided / reversed transactions |
| `customer_id` | `uuid` | YES | - | `FK -> customers(id)` | Foreign key referencing `customer` |
| `store_id` | `uuid` | YES | - | `FK -> stores(id)` | Foreign key referencing `store` |
| `user_id` | `uuid` | YES | - | `FK -> users(id)` | Foreign key referencing `user` |
| `voided_by` | `uuid` | YES | - | `FK -> users(id)` | Audit tracking for voided / reversed transactions |

**Outgoing Foreign Keys:**
- `customer_id` &rarr; [`customers(id)`](#customers)
- `store_id` &rarr; [`stores(id)`](#stores)
- `user_id` &rarr; [`users(id)`](#users)
- `voided_by` &rarr; [`users(id)`](#users)

**Domain Invariants & Business Logic:**
- Stores complete customer and store registration snapshots at time of checkout to guarantee legal immutability.
- Sale types: `DEBIT` (standard sale), `CREDIT` (credit sale/on account).
- Voiding requires authorization (`voided_by`), timestamp (`voided_at`), and an explicit `void_reason`.

---

#### `sale_items`
**Description:** Itemized line items belonging to sales invoices. Contains statutory HS/PCT code, UOM, and complete multi-tier Pakistan sales tax calculations.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.sale_item.SaleItem`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/sale_item/SaleItem.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `discount_amount` | `numeric(18,2)` | **NO** | - | - |  |
| `extra_tax_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `extra_tax_rate` | `numeric(18,4)` | **NO** | - | - | Statutory tax parameter or rate |
| `fbr_quantity` | `numeric(18,4)` | YES | - | - |  |
| `fed_amount` | `numeric(18,2)` | **NO** | - | - |  |
| `fed_rate` | `numeric(18,4)` | **NO** | - | - |  |
| `further_tax_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `further_tax_rate` | `numeric(18,4)` | **NO** | - | - | Statutory tax parameter or rate |
| `income_tax_withheld_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `income_tax_withheld_rate` | `numeric(18,4)` | **NO** | - | - | Statutory tax parameter or rate |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `line_total` | `numeric(18,2)` | **NO** | - | - |  |
| `pct_code` | `varchar(50)` | YES | - | - | Pakistan Customs Tariff / Harmonized System code (8 digits) |
| `product_name` | `varchar(255)` | **NO** | - | - |  |
| `quantity` | `numeric(18,2)` | **NO** | - | - |  |
| `retail_price` | `numeric(18,2)` | YES | - | - |  |
| `sales_tax_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `sales_tax_rate` | `numeric(18,4)` | **NO** | - | - | Statutory tax parameter or rate |
| `sales_tax_withheld_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `sales_tax_withheld_rate` | `numeric(18,4)` | **NO** | - | - | Statutory tax parameter or rate |
| `sku` | `varchar(255)` | YES | - | - |  |
| `sro_schedule_no` | `varchar(100)` | YES | - | - |  |
| `tax_base` | `numeric(18,2)` | YES | - | - | Statutory tax parameter or rate |
| `tax_basis` | `varchar(50)` | **NO** | - | - | Statutory tax parameter or rate |
| `tax_classification` | `varchar(50)` | **NO** | - | - | Statutory tax parameter or rate |
| `tax_details` | `text` | YES | - | - | Statutory tax parameter or rate |
| `tax_mode` | `varchar(50)` | **NO** | - | - | Statutory tax parameter or rate |
| `tax_rate` | `numeric(18,4)` | **NO** | - | - | Statutory tax parameter or rate |
| `taxable_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `total_tax_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `unit_price` | `numeric(18,2)` | **NO** | - | - |  |
| `uo_m` | `varchar(100)` | YES | - | - |  |
| `product_id` | `uuid` | YES | - | `FK -> products(id)` | Foreign key referencing `product` |
| `sale_id` | `uuid` | **NO** | - | `FK -> sales(id)` | Foreign key referencing `sale` |

**Outgoing Foreign Keys:**
- `product_id` &rarr; [`products(id)`](#products)
- `sale_id` &rarr; [`sales(id)`](#sales)

**Domain Invariants & Business Logic:**
- Calculates: Standard Sales Tax, Further Tax (3(1A)), Extra Tax, Federal Excise Duty (FED), Sales Tax Withheld (11th Schedule), and Income Tax Withheld (Section 153).
- Third Schedule items tax base is derived from `retail_price` * `quantity`.
- Tax-inclusive lines derive taxable base as `lineTotal / (1 + applicableRate)`.

---

#### `payments`
**Description:** Multi-mode financial payment receipts and disbursements covering checkout sales, customer debt settlements, and vendor AP payouts.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.payment.Payment`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/payment/Payment.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `amount` | `numeric(18,2)` | **NO** | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `description` | `text` | YES | - | - |  |
| `direction` | `varchar(255)` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `method` | `varchar(255)` | **NO** | - | - |  |
| `reference_number` | `varchar(255)` | YES | - | - |  |
| `void_reason` | `text` | YES | - | - | Audit tracking for voided / reversed transactions |
| `voided` | `boolean` | **NO** | - | - | Audit tracking for voided / reversed transactions |
| `voided_at` | `timestamptz` | YES | - | - | Audit tracking for voided / reversed transactions |
| `customer_id` | `uuid` | YES | - | `FK -> customers(id)` | Foreign key referencing `customer` |
| `sale_id` | `uuid` | YES | - | `FK -> sales(id)` | Foreign key referencing `sale` |
| `store_id` | `uuid` | YES | - | `FK -> stores(id)` | Foreign key referencing `store` |
| `user_id` | `uuid` | YES | - | `FK -> users(id)` | Foreign key referencing `user` |
| `vendor_id` | `uuid` | YES | - | `FK -> vendors(id)` | Foreign key referencing `vendor` |
| `voided_by` | `uuid` | YES | - | `FK -> users(id)` | Audit tracking for voided / reversed transactions |

**Outgoing Foreign Keys:**
- `customer_id` &rarr; [`customers(id)`](#customers)
- `sale_id` &rarr; [`sales(id)`](#sales)
- `store_id` &rarr; [`stores(id)`](#stores)
- `user_id` &rarr; [`users(id)`](#users)
- `vendor_id` &rarr; [`vendors(id)`](#vendors)
- `voided_by` &rarr; [`users(id)`](#users)

**Domain Invariants & Business Logic:**
- Payment methods: `CASH`, `BANK`, `CREDIT`.
- Direction: `INCOMING` (from customer) vs `OUTGOING` (to vendor/refund).
- Voiding preserves the original row and posts an offsetting reversing ledger entry.

---

#### `pos_info`
**Description:** Hardware terminal identification and POS software compliance registration data as required by FBR Tier-1 integration guidelines.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.pos_info.PosInfo`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/pos_info/PosInfo.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `is_active` | `boolean` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `pos_id` | `varchar(255)` | YES | - | - | Foreign key referencing `pos` |
| `pos_name` | `varchar(255)` | YES | - | - |  |
| `registration_number` | `varchar(255)` | YES | - | - |  |
| `software_name` | `varchar(255)` | YES | - | - |  |
| `software_version` | `varchar(255)` | YES | - | - |  |
| `vendor_name` | `varchar(255)` | YES | - | - |  |
| `vendor_ntn` | `varchar(255)` | YES | - | - |  |

**Domain Invariants & Business Logic:**
- Maintains POS terminal ID, software version, vendor NTN, and registration numbers.

---

### Financial Subledger & Statutory Tax

#### `ledger_entries`
**Description:** Unified financial double-entry subledger recording all debits and credits for customers and vendors. Append-only source of truth for accounts receivable and payable.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.ledger_entry.LedgerEntry`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/ledger_entry/LedgerEntry.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `amount` | `numeric(18,2)` | **NO** | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `description` | `text` | YES | - | - |  |
| `direction` | `varchar(255)` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `reference_number` | `varchar(255)` | YES | - | - |  |
| `type` | `varchar(255)` | **NO** | - | - |  |
| `void_reason` | `text` | YES | - | - | Audit tracking for voided / reversed transactions |
| `voided` | `boolean` | **NO** | - | - | Audit tracking for voided / reversed transactions |
| `voided_at` | `timestamptz` | YES | - | - | Audit tracking for voided / reversed transactions |
| `customer_id` | `uuid` | YES | - | `FK -> customers(id)` | Foreign key referencing `customer` |
| `payment_id` | `uuid` | YES | - | `FK -> payments(id)` | Foreign key referencing `payment` |
| `reversal_of_entry_id` | `uuid` | YES | - | `FK -> ledger_entries(id)` | Foreign key referencing `reversal_of_entry` |
| `sale_id` | `uuid` | YES | - | `FK -> sales(id)` | Foreign key referencing `sale` |
| `store_id` | `uuid` | YES | - | `FK -> stores(id)` | Foreign key referencing `store` |
| `user_id` | `uuid` | YES | - | `FK -> users(id)` | Foreign key referencing `user` |
| `vendor_id` | `uuid` | YES | - | `FK -> vendors(id)` | Foreign key referencing `vendor` |
| `voided_by` | `uuid` | YES | - | `FK -> users(id)` | Audit tracking for voided / reversed transactions |

**Outgoing Foreign Keys:**
- `customer_id` &rarr; [`customers(id)`](#customers)
- `payment_id` &rarr; [`payments(id)`](#payments)
- `reversal_of_entry_id` &rarr; [`ledger_entries(id)`](#ledger_entries)
- `sale_id` &rarr; [`sales(id)`](#sales)
- `store_id` &rarr; [`stores(id)`](#stores)
- `user_id` &rarr; [`users(id)`](#users)
- `vendor_id` &rarr; [`vendors(id)`](#vendors)
- `voided_by` &rarr; [`users(id)`](#users)

**Domain Invariants & Business Logic:**
- Append-only ledger. Reversals reference the original row via `reversal_of_entry_id`.
- Positive balance indicates party owes the store; negative indicates store owes the party.
- Every entry is linked to either a customer or a vendor, and optionally to a sale or payment.

---

#### `tax_ledgers`
**Description:** Statutory tax audit journal documenting all sales and purchase tax events for Annexure-C/A reporting, Section 8B reconciliation, and FBR monthly compliance.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.tax_ledger.TaxLedger`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/tax_ledger/TaxLedger.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `buyer_type` | `varchar(50)` | YES | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `direction` | `varchar(20)` | **NO** | - | - |  |
| `document_id` | `uuid` | **NO** | - | - | Foreign key referencing `document` |
| `document_item_id` | `uuid` | YES | - | - | Foreign key referencing `document_item` |
| `inadmissible_reason` | `text` | YES | - | - |  |
| `invoice_number` | `varchar(255)` | **NO** | - | - |  |
| `is_inadmissible` | `boolean` | **NO** | - | - |  |
| `is_recoverable` | `boolean` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `occurred_at` | `timestamptz` | **NO** | - | - |  |
| `party_cnic` | `varchar(50)` | YES | - | - |  |
| `party_id` | `uuid` | YES | - | - | Foreign key referencing `party` |
| `party_name` | `varchar(255)` | YES | - | - |  |
| `party_ntn` | `varchar(50)` | YES | - | - |  |
| `party_province` | `varchar(10)` | YES | - | - |  |
| `party_registration_status` | `varchar(50)` | **NO** | - | - |  |
| `party_strn` | `varchar(50)` | YES | - | - |  |
| `party_type` | `varchar(50)` | **NO** | - | - |  |
| `pct_code` | `varchar(50)` | YES | - | - | Pakistan Customs Tariff / Harmonized System code (8 digits) |
| `reversal_of_tax_entry_id` | `uuid` | YES | - | - | Foreign key referencing `reversal_of_tax_entry` |
| `sale_type` | `varchar(50)` | YES | - | - |  |
| `tax_amount` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `tax_period` | `varchar(7)` | **NO** | - | - | Statutory tax parameter or rate |
| `tax_rate` | `numeric(18,4)` | **NO** | - | - | Statutory tax parameter or rate |
| `tax_type` | `varchar(50)` | **NO** | - | - | Statutory tax parameter or rate |
| `taxable_base` | `numeric(18,2)` | **NO** | - | - | Statutory tax parameter or rate |
| `transaction_type` | `varchar(50)` | **NO** | - | - |  |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- Records direction: `OUTPUT` (sales) or `INPUT` (purchases).
- Categorizes taxes: Sales Tax, Further Tax, FED, Extra Tax, Withholding Tax.
- Tracks admissibility under Section 8 & Section 73 (banking channel verification) and Section 8B 90% adjustment restriction.

---

#### `tax_rules`
**Description:** Statutory tax rules catalog encoding legal tax rates, calculation rules, SRO references, and taxpayer applicability criteria.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.tax_rule.TaxRule`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/tax_rule/TaxRule.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `applies_to_unregistered_only` | `boolean` | **NO** | - | - |  |
| `applies_to_withholding_agents_only` | `boolean` | **NO** | - | - |  |
| `calculation_basis` | `varchar(50)` | **NO** | - | - |  |
| `code` | `varchar(100)` | **NO** | - | - |  |
| `date_created` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `effective_from` | `date` | **NO** | - | - |  |
| `effective_to` | `date` | YES | - | - |  |
| `is_default` | `boolean` | **NO** | - | - |  |
| `jurisdiction` | `varchar(50)` | **NO** | - | - |  |
| `last_updated` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `name` | `varchar(255)` | **NO** | - | - |  |
| `rate` | `numeric(18,4)` | **NO** | - | - |  |
| `sro_reference` | `varchar(255)` | YES | - | - |  |
| `tax_type` | `varchar(50)` | **NO** | - | - | Statutory tax parameter or rate |
| `taxpayer_category` | `varchar(50)` | **NO** | - | - | Statutory tax parameter or rate |

**Domain Invariants & Business Logic:**
- Specifies applicability: `applies_to_unregistered_only`, `applies_to_withholding_agents_only`, `taxpayer_category`.
- Date-bounded with `effective_from` and `effective_to`.

---

### Offline Sync Engine

#### `sync_transactions`
**Description:** Client sync journal recording atomic offline batch uploads from PowerSync/SQLite local edge terminals, ensuring transaction idempotency and auditability.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.sync.SyncTransaction`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/sync/SyncTransaction.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `applied_at` | `timestamptz` | **NO** | - | - |  |
| `operation_type` | `varchar(50)` | **NO** | - | - |  |
| `payload_hash` | `varchar(64)` | **NO** | - | - |  |
| `sequence_number` | `integer` | **NO** | - | - |  |
| `terminal_id` | `varchar(255)` | **NO** | - | - | Foreign key referencing `terminal` |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |
| `user_id` | `uuid` | **NO** | - | `FK -> users(id)` | Foreign key referencing `user` |

**Outgoing Foreign Keys:**
- `store_id` &rarr; [`stores(id)`](#stores)
- `user_id` &rarr; [`users(id)`](#users)

**Domain Invariants & Business Logic:**
- Enforces client transaction ID deduplication.
- Tracks sync status (`PENDING`, `APPLIED`, `REJECTED`) and entity count manifests.

---

### FBR Digital Invoicing & Fiscal Reporting

#### `store_fbr_settings`
**Description:** Store-level FBR compliance configuration, including environment (SANDBOX/PRODUCTION), provider mode, testing scenarios, and default retail customer mapping.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.fbr.StoreFbrSettings`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/fbr/StoreFbrSettings.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `assigned_scenario_ids` | `varchar(255)` | YES | - | - |  |
| `business_activity` | `varchar(100)` | YES | - | - |  |
| `config_version` | `integer` | **NO** | - | - |  |
| `created_at` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `default_sale_type_id` | `varchar(100)` | YES | - | - | Foreign key referencing `default_sale_type` |
| `dispatch_generation` | `bigint` | **NO** | - | - |  |
| `environment` | `varchar(50)` | **NO** | - | - |  |
| `integration_provider` | `varchar(100)` | **NO** | - | - |  |
| `last_disable_config_version` | `integer` | YES | - | - |  |
| `onboarding_status` | `varchar(50)` | **NO** | - | - |  |
| `onboarding_step` | `integer` | **NO** | - | - |  |
| `readiness_checks_json` | `text` | YES | - | - |  |
| `registration_status` | `varchar(50)` | **NO** | - | - |  |
| `reporting_enabled` | `boolean` | **NO** | - | - |  |
| `sector` | `varchar(100)` | YES | - | - |  |
| `seller_province_code` | `varchar(10)` | **NO** | - | - |  |
| `updated_at` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `default_customer_id` | `uuid` | YES | - | `FK -> customers(id)` | Foreign key referencing `default_customer` |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `default_customer_id` &rarr; [`customers(id)`](#customers)
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- 1-to-1 link with `stores(id)`.
- Controls `reporting_enabled` switch and dispatch generation versions.

---

#### `fbr_credential_bindings`
**Description:** Encrypted credential vault storing store-specific digital signature keys, bearer tokens, POS registration numbers, and client secrets for FBR gateways.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.fbr.FbrCredentialBinding`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/fbr/FbrCredentialBinding.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `active` | `boolean` | **NO** | - | - |  |
| `created_at` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `credential_version` | `integer` | **NO** | - | - |  |
| `encrypted_token` | `text` | **NO** | - | - |  |
| `environment` | `varchar(50)` | **NO** | - | - |  |
| `expires_at` | `timestamptz` | YES | - | - |  |
| `key_version` | `integer` | **NO** | - | - |  |
| `secret_reference` | `varchar(255)` | **NO** | - | - |  |
| `taxpayer_identity` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `updated_at` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- Scoped to `stores(id)`.
- Tracks active credential versions and activation status.

---

#### `fbr_reporting_intents`
**Description:** Audit record of fiscal reporting intent, triggered whenever a sale, credit note, or void action is queued for FBR submission.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.fbr.FbrReportingIntent`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/fbr/FbrReportingIntent.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `business_operation_id` | `uuid` | **NO** | - | - | Foreign key referencing `business_operation` |
| `created_at` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `eligibility_proposal` | `varchar(50)` | **NO** | - | - |  |
| `eligibility_reason` | `text` | YES | - | - |  |
| `environment` | `varchar(50)` | **NO** | - | - |  |
| `origin_terminal_id` | `varchar(255)` | YES | - | - | Foreign key referencing `origin_terminal` |
| `posting_config_json` | `text` | **NO** | - | - |  |
| `posting_config_version` | `integer` | **NO** | - | - |  |
| `posting_dispatch_generation` | `bigint` | YES | - | - |  |
| `purchase_id` | `uuid` | YES | - | - | Foreign key referencing `purchase` |
| `return_id` | `uuid` | YES | - | - | Foreign key referencing `return` |
| `snapshot_schema_version` | `integer` | **NO** | - | - |  |
| `source_hash` | `varchar(64)` | **NO** | - | - |  |
| `source_kind` | `varchar(50)` | **NO** | - | - |  |
| `source_snapshot_json` | `text` | **NO** | - | - |  |
| `taxpayer_identity` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `original_actor_id` | `uuid` | YES | - | `FK -> users(id)` | Foreign key referencing `original_actor` |
| `sale_id` | `uuid` | YES | - | `FK -> sales(id)` | Foreign key referencing `sale` |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `original_actor_id` &rarr; [`users(id)`](#users)
- `sale_id` &rarr; [`sales(id)`](#sales)
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- Precedes fiscal document compilation.
- Captures the originating sale and user.

---

#### `fbr_documents`
**Description:** Canonical FBR fiscal document entity storing the exact serialized JSON payload sent to FBR, FBR-assigned invoice number, QR code URL, and compliance status.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.fbr.FbrDocument`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/fbr/FbrDocument.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `accepted_at` | `timestamptz` | YES | - | - |  |
| `actionable_error` | `text` | YES | - | - |  |
| `contract_profile` | `varchar(50)` | **NO** | - | - |  |
| `created_at` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `eligibility` | `varchar(50)` | **NO** | - | - |  |
| `environment` | `varchar(50)` | **NO** | - | - |  |
| `fbr_dated_raw` | `varchar(255)` | YES | - | - |  |
| `fbr_invoice_id` | `varchar(255)` | YES | - | - | Foreign key referencing `fbr_invoice` |
| `origin_terminal_id` | `varchar(255)` | YES | - | - | Foreign key referencing `origin_terminal` |
| `posting_config_json` | `text` | **NO** | - | - |  |
| `purchase_id` | `uuid` | YES | - | - | Foreign key referencing `purchase` |
| `return_id` | `uuid` | YES | - | - | Foreign key referencing `return` |
| `snapshot_schema_version` | `integer` | **NO** | - | - |  |
| `source_hash` | `varchar(64)` | **NO** | - | - |  |
| `source_kind` | `varchar(50)` | **NO** | - | - |  |
| `source_snapshot_json` | `text` | **NO** | - | - |  |
| `state` | `varchar(50)` | **NO** | - | - |  |
| `state_version` | `integer` | **NO** | - | - |  |
| `taxpayer_identity` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `updated_at` | `timestamptz` | **NO** | - | - | UTC last modification timestamp |
| `intent_id` | `uuid` | **NO** | - | `FK -> fbr_reporting_intents(id)` | Foreign key referencing `intent` |
| `original_actor_id` | `uuid` | YES | - | `FK -> users(id)` | Foreign key referencing `original_actor` |
| `original_document_id` | `uuid` | YES | - | `FK -> fbr_documents(id)` | Foreign key referencing `original_document` |
| `sale_id` | `uuid` | YES | - | `FK -> sales(id)` | Foreign key referencing `sale` |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `intent_id` &rarr; [`fbr_reporting_intents(id)`](#fbr_reporting_intents)
- `original_actor_id` &rarr; [`users(id)`](#users)
- `original_document_id` &rarr; [`fbr_documents(id)`](#fbr_documents)
- `sale_id` &rarr; [`sales(id)`](#sales)
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- Linked 1-to-1 with `fbr_reporting_intents(id)`.
- Credit/Debit notes reference original document via `original_document_id`.
- Transitions through states: `READY`, `SENDING`, `ACCEPTED`, `REJECTED`, `NEEDS_ATTENTION`.

---

#### `fbr_submission_jobs`
**Description:** Background asynchronous queue dispatching FBR document payloads to PRAL servers with retry backoff, attempt counting, and error handling.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.fbr.FbrSubmissionJob`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/fbr/FbrSubmissionJob.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `blocked_reason` | `text` | YES | - | - |  |
| `claim_token` | `varchar(255)` | YES | - | - |  |
| `claimed_at` | `timestamptz` | YES | - | - |  |
| `command_id` | `uuid` | YES | - | - | Foreign key referencing `command` |
| `created_at` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `dispatch_generation` | `bigint` | **NO** | - | - |  |
| `expected_state` | `varchar(50)` | **NO** | - | - |  |
| `expected_state_version` | `integer` | **NO** | - | - |  |
| `finished_at` | `timestamptz` | YES | - | - |  |
| `heartbeat_at` | `timestamptz` | YES | - | - |  |
| `revision_id` | `uuid` | YES | - | - | Foreign key referencing `revision` |
| `status` | `varchar(50)` | **NO** | - | - | Operational row status (ACTIVE / INACTIVE) |
| `trigger` | `varchar(50)` | **NO** | - | - |  |
| `worker_id` | `varchar(255)` | YES | - | - | Foreign key referencing `worker` |
| `document_id` | `uuid` | **NO** | - | `FK -> fbr_documents(id)` | Foreign key referencing `document` |
| `initial_intent_id` | `uuid` | YES | - | `FK -> fbr_reporting_intents(id)` | Foreign key referencing `initial_intent` |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `document_id` &rarr; [`fbr_documents(id)`](#fbr_documents)
- `initial_intent_id` &rarr; [`fbr_reporting_intents(id)`](#fbr_reporting_intents)
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- Jobs transition: `PENDING` -> `STARTED` -> `FINISHED` or `PAUSED`.
- Tracks max attempts and next scheduled retry time.

---

#### `fbr_api_exchanges`
**Description:** Raw HTTP request and response trace log for every network interaction with the FBR Digital Invoicing API, storing sanitized payloads and cryptographic hashes.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.fbr.FbrApiExchange`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/fbr/FbrApiExchange.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `command_id` | `uuid` | YES | - | - | Foreign key referencing `command` |
| `credential_version` | `integer` | **NO** | - | - |  |
| `environment` | `varchar(50)` | **NO** | - | - |  |
| `fbr_dated_raw` | `varchar(255)` | YES | - | - |  |
| `fbr_invoice_id` | `varchar(255)` | YES | - | - | Foreign key referencing `fbr_invoice` |
| `finished_at` | `timestamptz` | YES | - | - |  |
| `http_status` | `integer` | YES | - | - |  |
| `item_results_json` | `text` | YES | - | - |  |
| `method` | `varchar(10)` | **NO** | - | - |  |
| `normalized_errors_json` | `text` | YES | - | - |  |
| `operation_kind` | `varchar(50)` | **NO** | - | - |  |
| `outcome` | `varchar(50)` | YES | - | - |  |
| `request_body_text` | `text` | **NO** | - | - |  |
| `request_hash` | `varchar(64)` | **NO** | - | - |  |
| `response_body_text` | `text` | YES | - | - |  |
| `sanitized_request_headers` | `text` | YES | - | - |  |
| `sanitized_response_headers` | `text` | YES | - | - |  |
| `sanitized_url` | `varchar(500)` | **NO** | - | - |  |
| `started_at` | `timestamptz` | **NO** | - | - |  |
| `taxpayer_identity` | `varchar(255)` | **NO** | - | - | Statutory tax parameter or rate |
| `transport_certainty` | `varchar(50)` | YES | - | - |  |
| `transport_error_code` | `varchar(100)` | YES | - | - |  |
| `transport_error_detail` | `text` | YES | - | - |  |
| `credential_binding_id` | `uuid` | YES | - | `FK -> fbr_credential_bindings(id)` | Foreign key referencing `credential_binding` |
| `document_id` | `uuid` | YES | - | `FK -> fbr_documents(id)` | Foreign key referencing `document` |
| `job_id` | `uuid` | YES | - | `FK -> fbr_submission_jobs(id)` | Foreign key referencing `job` |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `credential_binding_id` &rarr; [`fbr_credential_bindings(id)`](#fbr_credential_bindings)
- `document_id` &rarr; [`fbr_documents(id)`](#fbr_documents)
- `job_id` &rarr; [`fbr_submission_jobs(id)`](#fbr_submission_jobs)
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- Captures sanitized URL, HTTP method, headers, request body, response body, and status.
- Maintains SHA-256 `request_hash` for audit non-repudiation.

---

#### `fbr_action_commands`
**Description:** Command sourcing audit trail capturing administrative interventions, such as manual retries, metadata corrections, void reversals, and reconciliations.

- **JPA Entity Class:** [`com.sastapos.sasta_pos.fbr.FbrActionCommand`](file:///home/abdur/Documents/Projects/pos/sastaPos/backend/src/main/java/com/sastapos/sasta_pos/fbr/FbrActionCommand.java)
- **Primary Key:** `id`

| Column Name | Type | Nullable | Default | Constraints | Description |
|:---|:---|:---:|:---|:---|:---|
| `id` | `uuid` | **NO** | - | `PK` | Unique identifier (UUID v4) |
| `action` | `varchar(50)` | **NO** | - | - |  |
| `business_operation_id` | `uuid` | YES | - | - | Foreign key referencing `business_operation` |
| `created_at` | `timestamptz` | **NO** | - | - | UTC creation timestamp |
| `evidence_json` | `text` | YES | - | - |  |
| `expected_state_version` | `integer` | YES | - | - |  |
| `operation_sequence` | `integer` | YES | - | - |  |
| `payload_hash` | `varchar(64)` | YES | - | - |  |
| `payload_json` | `text` | YES | - | - |  |
| `processed_at` | `timestamptz` | YES | - | - |  |
| `reason` | `text` | YES | - | - |  |
| `receipt_code` | `varchar(50)` | YES | - | - |  |
| `receipt_message` | `text` | YES | - | - |  |
| `receipt_status` | `varchar(50)` | **NO** | - | - |  |
| `reservation_id` | `uuid` | YES | - | - | Foreign key referencing `reservation` |
| `reservation_status` | `varchar(50)` | YES | - | - |  |
| `reserved_document_version` | `integer` | YES | - | - |  |
| `reserved_operation_id` | `uuid` | YES | - | - | Foreign key referencing `reserved_operation` |
| `result_state_version` | `integer` | YES | - | - |  |
| `target_attempt_id` | `uuid` | YES | - | - | Foreign key referencing `target_attempt` |
| `target_revision_id` | `uuid` | YES | - | - | Foreign key referencing `target_revision` |
| `terminal_id` | `varchar(255)` | YES | - | - | Foreign key referencing `terminal` |
| `actor_id` | `uuid` | YES | - | `FK -> users(id)` | Foreign key referencing `actor` |
| `document_id` | `uuid` | YES | - | `FK -> fbr_documents(id)` | Foreign key referencing `document` |
| `intent_id` | `uuid` | YES | - | `FK -> fbr_reporting_intents(id)` | Foreign key referencing `intent` |
| `result_job_id` | `uuid` | YES | - | `FK -> fbr_submission_jobs(id)` | Foreign key referencing `result_job` |
| `store_id` | `uuid` | **NO** | - | `FK -> stores(id)` | Foreign key referencing `store` |

**Outgoing Foreign Keys:**
- `actor_id` &rarr; [`users(id)`](#users)
- `document_id` &rarr; [`fbr_documents(id)`](#fbr_documents)
- `intent_id` &rarr; [`fbr_reporting_intents(id)`](#fbr_reporting_intents)
- `result_job_id` &rarr; [`fbr_submission_jobs(id)`](#fbr_submission_jobs)
- `store_id` &rarr; [`stores(id)`](#stores)

**Domain Invariants & Business Logic:**
- Maintains optimistic locking version markers (`expected_state_version`, `result_state_version`).
- Stores command evidence in `evidence_json`.

---

## 4. Foreign Key & Referential Integrity Matrix

Complete index of all 62 foreign key constraints established across the 26 tables:

| Source Table | Source Column | Target Table | Target Column | Delete Action | Constraint Name |
|:---|:---|:---|:---|:---|:---|
| `customers` | `store_id` | `stores` | `id` | `NO ACTION` | `fkfo2nbino9sutm98o6hbac74ue` |
| `fbr_action_commands` | `actor_id` | `users` | `id` | `NO ACTION` | `fkba5jwmgpxn4s1s4arh4qcw60m` |
| `fbr_action_commands` | `document_id` | `fbr_documents` | `id` | `NO ACTION` | `fkkpgh1gckj9ji0vu92opk7bd2m` |
| `fbr_action_commands` | `intent_id` | `fbr_reporting_intents` | `id` | `NO ACTION` | `fk3v9fg4eqms87bl6le5ua4eypm` |
| `fbr_action_commands` | `result_job_id` | `fbr_submission_jobs` | `id` | `NO ACTION` | `fklubqjybw34tn0l9pxum9ghc12` |
| `fbr_action_commands` | `store_id` | `stores` | `id` | `NO ACTION` | `fko7g3a9gv9ce58hf7h4q19xrfg` |
| `fbr_api_exchanges` | `credential_binding_id` | `fbr_credential_bindings` | `id` | `NO ACTION` | `fk1lsux88jyx5xfxqvwmvv3o9o9` |
| `fbr_api_exchanges` | `document_id` | `fbr_documents` | `id` | `NO ACTION` | `fkej6hyayxidc43y4p6rbvopx2x` |
| `fbr_api_exchanges` | `job_id` | `fbr_submission_jobs` | `id` | `NO ACTION` | `fkt3e85sit4jnqmt2h7kyvage6a` |
| `fbr_api_exchanges` | `store_id` | `stores` | `id` | `NO ACTION` | `fkljftnpief2ljjh67s32uski6q` |
| `fbr_credential_bindings` | `store_id` | `stores` | `id` | `NO ACTION` | `fkj807enxke0kl11pjo75diuuhi` |
| `fbr_documents` | `intent_id` | `fbr_reporting_intents` | `id` | `NO ACTION` | `fk4qtq6kmd3ah8spateoip1pd1q` |
| `fbr_documents` | `original_actor_id` | `users` | `id` | `NO ACTION` | `fkeldq2mbpbjblk79primfpk7eh` |
| `fbr_documents` | `original_document_id` | `fbr_documents` | `id` | `NO ACTION` | `fk10jafyw9wfyo0p5374rp8ofs4` |
| `fbr_documents` | `sale_id` | `sales` | `id` | `NO ACTION` | `fk2fe2c0khtmwr2t7fh5bmeruou` |
| `fbr_documents` | `store_id` | `stores` | `id` | `NO ACTION` | `fkoxhmjn13gpnfw6r64s8fkek3m` |
| `fbr_reporting_intents` | `original_actor_id` | `users` | `id` | `NO ACTION` | `fkqh62j3svql3g3yn161cqm4r9h` |
| `fbr_reporting_intents` | `sale_id` | `sales` | `id` | `NO ACTION` | `fk9xi9msh7bvvpomji70sf8jv7i` |
| `fbr_reporting_intents` | `store_id` | `stores` | `id` | `NO ACTION` | `fkicffqxnkve8wrr7v0nga7h3yh` |
| `fbr_submission_jobs` | `document_id` | `fbr_documents` | `id` | `NO ACTION` | `fkho1ej4vt7uj46htq33plpy1kn` |
| `fbr_submission_jobs` | `initial_intent_id` | `fbr_reporting_intents` | `id` | `NO ACTION` | `fke4oqq7v9q9fumu69flp90kl3p` |
| `fbr_submission_jobs` | `store_id` | `stores` | `id` | `NO ACTION` | `fkb7q4i6owuudciur9i5qe7nsf7` |
| `ledger_entries` | `customer_id` | `customers` | `id` | `NO ACTION` | `fkfy6e9qycl2fl7pbp08v1tyxq` |
| `ledger_entries` | `payment_id` | `payments` | `id` | `NO ACTION` | `fkat5i4j0ine9d0j2fisvg6s0kd` |
| `ledger_entries` | `reversal_of_entry_id` | `ledger_entries` | `id` | `NO ACTION` | `fkde1gkj70mjvrmxrn9n022gfyl` |
| `ledger_entries` | `sale_id` | `sales` | `id` | `NO ACTION` | `fkb6f1i19gqnkn3rt35m4uxun8y` |
| `ledger_entries` | `store_id` | `stores` | `id` | `NO ACTION` | `fkn5gdbvu1ji0x82snwyshiop7p` |
| `ledger_entries` | `user_id` | `users` | `id` | `NO ACTION` | `fk6vw5a0k43cjuxvn3t60dfxnf7` |
| `ledger_entries` | `vendor_id` | `vendors` | `id` | `NO ACTION` | `fkruimb6dyaxw9w4a2pnf1xlh0d` |
| `ledger_entries` | `voided_by` | `users` | `id` | `NO ACTION` | `fkmv79ri6n3dr87gc9mux9b8092` |
| `password_reset_tokens` | `user_id` | `users` | `id` | `NO ACTION` | `fkk3ndxg5xp6v7wd4gjyusp15gq` |
| `payments` | `customer_id` | `customers` | `id` | `NO ACTION` | `fk45dp0030s8e3myd8n6ky4e79g` |
| `payments` | `sale_id` | `sales` | `id` | `NO ACTION` | `fkl5ax948m03dbdcy3i0aql4jil` |
| `payments` | `store_id` | `stores` | `id` | `NO ACTION` | `fkbij7n40wgre1y1d9pjhp1qcpp` |
| `payments` | `user_id` | `users` | `id` | `NO ACTION` | `fkj94hgy9v5fw1munb90tar2eje` |
| `payments` | `vendor_id` | `vendors` | `id` | `NO ACTION` | `fki72m8syorg305u7rjievjeiia` |
| `payments` | `voided_by` | `users` | `id` | `NO ACTION` | `fkcmqsbrnxk5q6qq18fsc5clyp2` |
| `product_tax_categories` | `product_id` | `products` | `id` | `NO ACTION` | `fkdm0sx1ths9lxibb7ky1i31e6j` |
| `product_tax_categories` | `tax_category_id` | `tax_categories` | `id` | `NO ACTION` | `fkpfqbhxtjl8x74sm681qiqcjil` |
| `products` | `store_id` | `stores` | `id` | `NO ACTION` | `fkgcyffheofvmy2x5l78xam63mc` |
| `products` | `units_of_measure_id` | `units_of_measures` | `id` | `NO ACTION` | `fkrlp5c6ys2dkj5ehuv0saji4xi` |
| `sale_items` | `product_id` | `products` | `id` | `NO ACTION` | `fk8g0sjiqs7tg055o06p6wawu39` |
| `sale_items` | `sale_id` | `sales` | `id` | `NO ACTION` | `fk7tcpbc5c5mpnm8fl2phl8ep7l` |
| `sales` | `customer_id` | `customers` | `id` | `NO ACTION` | `fkd94vrikapjd2ews1k4lb71sfg` |
| `sales` | `store_id` | `stores` | `id` | `NO ACTION` | `fko2i450qq9qv6es5i7l8e397c5` |
| `sales` | `user_id` | `users` | `id` | `NO ACTION` | `fk5bgaw8g0rrbqdvafq36g58smk` |
| `sales` | `voided_by` | `users` | `id` | `NO ACTION` | `fkc3dk03rdu4d3ka0x8jxkjabfs` |
| `stock_movements` | `product_id` | `products` | `id` | `NO ACTION` | `fkjcaag8ogfjxpwmqypi1wfdaog` |
| `stock_movements` | `sale_id` | `sales` | `id` | `NO ACTION` | `fkftpa09qse1j6ph1iyg6mnaauv` |
| `stock_movements` | `sale_item_id` | `sale_items` | `id` | `NO ACTION` | `fk25t278rab9sh5bpsl237ts2c7` |
| `stock_movements` | `store_id` | `stores` | `id` | `NO ACTION` | `fk5nvt0t52amobvesm3m55np6cy` |
| `stock_movements` | `user_id` | `users` | `id` | `NO ACTION` | `fkfqq1iu0gt0la6ruk2o62bry5v` |
| `store_fbr_settings` | `default_customer_id` | `customers` | `id` | `NO ACTION` | `fknrxd9hj0pkcucbpv428gct3wq` |
| `store_fbr_settings` | `store_id` | `stores` | `id` | `NO ACTION` | `fk1h99rprcmg9ytngdxmudniak0` |
| `stores` | `store_settings_id` | `business_settings` | `id` | `NO ACTION` | `fkjj9byw16mgh86r1xrhgj6d38m` |
| `sync_transactions` | `store_id` | `stores` | `id` | `NO ACTION` | `fkm178dg9phpyfeiis5w3eeldwt` |
| `sync_transactions` | `user_id` | `users` | `id` | `NO ACTION` | `fkm346vo87xwcub1hm6silwdalw` |
| `tax_categories` | `store_id` | `stores` | `id` | `NO ACTION` | `fkpjlebegiangq9pql9uxfa8yfr` |
| `tax_ledgers` | `store_id` | `stores` | `id` | `NO ACTION` | `fkhy9ae3cyrat6ofxf5ped5dlwt` |
| `units_of_measures` | `base_unit_id` | `units_of_measures` | `id` | `NO ACTION` | `fk2unuj3ufgefok07on5mgsxgqt` |
| `users` | `store_id` | `stores` | `id` | `NO ACTION` | `fk7wra86jadsraitoewujbjj1pd` |
| `vendors` | `store_id` | `stores` | `id` | `NO ACTION` | `fk74wmala5gt9a8m95dyasoyl8g` |

---

## 5. Pakistan Statutory Tax & FBR Regulatory Invariants

The database schema enforces compliance with Pakistan tax legislation and FBR PRAL Digital Invoicing v1.12:

1. **Sales Tax Registration Requirement (Sales Tax Act 1990 Section 3(1) & Section 23):**
   - Unregistered stores (`sales_tax_registration_status = 'UNREGISTERED'`) cannot legally levy sales tax or issue tax invoices.
   - Registered stores must have a validated Sales Tax Registration Number (STRN) snapshotted on the sale header (`store_strn_snapshot`).

2. **Further Tax on Unregistered Supplies (Section 3(1A)):**
   - Supplies of taxable items to unregistered persons without an active STRN attract Further Tax (standard 4%), except for Third Schedule goods, zero-rated goods, exempt goods, or supplies to end consumers in retail.
   - Further Tax is recorded in `sale_items.further_tax_amount` and is non-adjustable against input tax.

3. **Third Schedule Goods (Section 3(2)(a)):**
   - Goods listed under the Third Schedule are taxed strictly on Printed Maximum Retail Price (`retail_price`), irrespective of wholesale discounts or agreed transaction prices (`tax_basis = 'RETAIL_PRICE'`).

4. **Federal Excise Duty (FED) (FED Act 2005 Section 2(46)(a)):**
   - FED when applicable forms part of the taxable base for sales tax computation (`products.fed_applicable`, `products.fed_rate`).

5. **Tax Withholdings (11th Schedule & Section 153):**
   - Sales tax withholding (11th Schedule) and Income tax withholding (Income Tax Ordinance Section 153) are treated as receivables/deductions from customer payments, reducing net cash payable without altering statutory gross tax liabilities.

6. **Input Tax Admissibility & Section 8B Restriction:**
   - Input tax adjustments are validated against Section 73 banking channel requirements and Section 8B (90% output tax ceiling for non-corporate entities).

7. **Fiscal Audit Non-Repudiation (FBR Digital Invoicing v1.12):**
   - FBR documents (`fbr_documents`) preserve exact JSON payloads, SHA-256 hashes (`request_hash`), FBR invoice IDs, and validation receipts.
   - Credit notes / reversals require `original_document_id` references to satisfy FBR reversal gates.
