# DB Schema

> This document includes the planned vendor, purchase, return, inventory, costing, and offline contracts. These additions are not a claim that migrations or application code already implement them. See [use-cases.md](./use-cases.md) for validation and transaction rules.

## Shared rules
- All business rows have an id UUID, generated on the terminal before writing to local SQLite; createdAt and updatedAt UTC datetimes where not listed separately.
- Store-scoped rows have store_id UUID, can't be null. Child rows must reference parents in the same store; the backend validates this even for sync uploads.
- Money uses NUMERIC(18,2), quantity uses NUMERIC(18,2), unit costs and average costs use NUMERIC(18,6). Intermediate tax calculations, rates, and allocation factors use NUMERIC(18,4) or NUMERIC(18,6). Calculate with decimal arithmetic, not binary floating point; round final money amounts to 2 decimals, half-up. SQLite must use exact scaled-integer/decimal handling, not REAL arithmetic for financial calculations.
- Posted financial rows, stock movements, ledger entries, and tax ledgers are append-only; only documented status/audit fields may change. Reversals preserve and reference originals.
- Zero monetary effects create no zero-amount payment/ledger rows; a free goods receipt/return may still have a positive-quantity stock movement.
- Pakistan taxation rules:
  - Unregistered stores (without verified STRN) cannot charge sales tax or issue tax invoices (Sales Tax Act 1990, Section 3(1) and Section 23).
  - Trade discount (Section 2(46)) shown on the tax invoice reduces the taxable base before sales tax is calculated.
  - Tax-inclusive pricing derives exclusive taxable base as: Base = Inclusive / (1 + applicable rate).
  - Supplies of taxable goods to unregistered persons (without active STRN) attract Further Tax under Section 3(1A) (standard 4%), except for Third Schedule goods, zero-rated goods, exempt goods, or supplies to end consumers in retail. Further Tax is non-adjustable against input tax.
  - Third Schedule goods (Section 3(2)(a)) are taxed on Printed Maximum Retail Price (MRP), regardless of the wholesale discounted selling price.
  - Federal Excise Duty (FED) when applicable in duty mode forms part of the taxable base for sales tax (Section 2(46)(a)).
  - Withholding taxes: Sales tax withholding (11th Schedule) and Income tax withholding (Income Tax Ordinance Section 153) are recorded as receivables/deductions from customer payments, reducing net payable cash without altering gross sales revenue or statutory tax liability.
  - Input tax adjustments are subject to admissibility under Section 8 (banking channel requirement under Section 73, valid STRN, taxable use) and restricted to 90% of output tax for non-corporate entities under Section 8B.
- Only one writing terminal per store is supported for now. Multi-terminal stock conflicts, concurrent numbering, and cost reconciliation are deferred, not silently resolved by last-write-wins.
- A business can have separate customer and vendor accounts. Their balances are never automatically netted.
- For both customers and vendors: accountBalance = sum(DEBIT amounts) - sum(CREDIT amounts), including original and reversing entries, even when an original is marked voided.
- Positive balance means the party owes the store; negative means the store owes the party. UI uses explicit labels and absolute amounts, not raw signs.
- Business transaction identity and retry handling are defined in table 20; local writes and backend uploads must preserve the whole transaction.
- Required posting fields/child rows below apply to completed documents. Drafts retain incomplete proposals in draftData, initialize header money to zero where necessary, and create no posted payment/movement/ledger rows.

## All tables and properties

### 1. users
- name string, can't be null
- email string, globally unique
- password_hash text, can't be null
- role enum (OWNER, CASHIER, GLOBAL_ADMIN), default to CASHIER
- status enum (ACTIVE, IN_ACTIVE), default to ACTIVE

- can have one store, store_id UUID, can be null, default to null, (it will be null when user signed up but store is not yet created)
- can have many sales, sales done by this user
- can have many purchases, returns, payments, and stock movements recorded by this user

### 2. stores
- name string, can't be null
- ntn string, can't be null, globally unique
- address string, default to null
- currencyCode string, default to PKR
- timezone string, default to Asia/Karachi
- status enum (ACTIVE, IN_ACTIVE), default to ACTIVE
- salesTaxRegistrationStatus enum (REGISTERED, UNREGISTERED), can't be null, default to UNREGISTERED
- strn string, can be null, default to null (separate from ntn; required when salesTaxRegistrationStatus = REGISTERED)
- taxpayerCategory enum (INDIVIDUAL, AOP, COMPANY), can't be null, default to INDIVIDUAL (governs Section 8B 90% input tax restriction and customer Section 153 WHT rates)
- sellerProvinceCode string, can't be null, default to "PB" (e.g. PB, SD, KP, BA, ICT; identifies jurisdiction)
- isWithholdingAgent boolean, can't be null, default to false (indicates store is designated withholding agent under 11th Schedule / Section 153)

- have many users, all staff and owners
- have one store_setting, can't be null
- can have many products
- can have many customers
- can have many vendors
- can have many sales
- can have many purchases and returns
- can have many stock_movements
- can have many tax_rules and tax_ledgers

### 3. products
- name string, can't be null
- sku string, default to null, unique in store (store specific code)
- barCode string, default to null
- pctCode string, can't be null, unique per store (Pakistan Customs Tariff / Harmonized System HS code, 8 digits e.g. 0902.4010)
- description text, default to null
- unitPrice NUMERIC(18,2), can't be null, default to 0.0 (default selling price; a sale may explicitly override its own snapshotted price)
- stockQuantity NUMERIC(18,2), default to 0.0
- averageCost NUMERIC(18,6), can be null until cost is known; system-managed moving weighted-average cost, never a replacement for purchase-item history
- inventoryValue NUMERIC(18,2), can be null for unvalued historical stock; system-managed carrying value
- costStatus enum (KNOWN, UNKNOWN), can't be null, default to UNKNOWN (unknown cost is never silently treated as zero)
- taxBasis enum (TRANSACTION_VALUE, RETAIL_PRICE, FIXED_RATE_WEIGHT), can't be null, default to TRANSACTION_VALUE (RETAIL_PRICE specifies Third Schedule goods)
- retailPrice NUMERIC(18,2), can be null (Printed Maximum Retail Price MRP; mandatory when taxBasis = RETAIL_PRICE)
- taxClassification enum (STANDARD_RATED, REDUCED_RATED, ZERO_RATED, EXEMPT, THIRD_SCHEDULE), can't be null, default to STANDARD_RATED
- sroScheduleNo string, can be null (e.g. "Third Schedule", "Fifth Schedule", "Sixth Schedule Table-1", "Eighth Schedule Table-1 Item 25")
- fedApplicable boolean, can't be null, default to false (Federal Excise Duty applicability)
- fedRate NUMERIC(18,4), can't be null, default to 0.0 (percentage, e.g. 10 means 10%)
- fedCalculationType enum (PERCENTAGE_OF_RETAIL_PRICE, PERCENTAGE_OF_VALUE, SPECIFIC_FIXED), can't be null, default to PERCENTAGE_OF_VALUE
- status enum (ACTIVE, IN_ACTIVE), default to ACTIVE (store can hide a product instead of deleting it)
- createdAt datetime, can't be null, default to current date time

- have one unit_of_measure, -> unit_of_measure_id UUID, can't be null
- can have many tax_categories, a product can have many texes on it
- can have many stock_movements
- belongs to store or have one store
- can have many sale_items
- can have many purchase_items and return_items

### 4. unit_of_measures
- Global reference table (system-wide, not store scoped). Defines commercial and FBR-mandated statutory units of measurement.
- name string, can't be null, globally unique (e.g. "Pieces", "Kilogram", "Carton", "40KG Maund", "Liter", "Bag")
- symbol string, can't be null, globally unique (e.g. "pcs", "kg", "ctn", "40kg", "l", "bag")
- allowsFraction boolean, default to true (false for countable units like Pieces, Dozen, Packs; true for KG, Liter, Meter)
- fbrUomCode string, can be null (official FBR PRAL UOM code from Technical Specification Section 4.3, e.g. "U1000069" for Pieces, "U1000013" for KG, "U1000009" for Liter, "U1000008" for 40KG, "U1000012" for Bag, "U1000003" for MT)
- fbrUomDescription string, can be null (exact official string sent in FBR Digital Invoicing API v1.12 line item "uoM" field; validated by FBR against permitted HS_UOM codes for the product's PCT code)
- isFbrStandard boolean, default false (true for the 30 official statutory FBR units)
- baseUnitId UUID, can be null (FK to unit_of_measures; points to standard statutory base unit when this unit represents wholesale packaging, e.g. Carton -> Pieces, or Tin -> Liter)
- conversionFactor NUMERIC(18,4), default 1.0000 (multiplier to convert trading quantity to statutory base unit quantity: statutoryQuantity = quantity * conversionFactor)
- status enum (ACTIVE, IN_ACTIVE), default to ACTIVE

- can have many products

### 5. sales
- invoiceNumber string, required when posted, null on draft, unique per store
- saleType enum (DEBIT, CREDIT), can't be null
- subtotal NUMERIC(18,2), can't be null (exclusive gross line values before discount)
- discountAmount NUMERIC(18,2), can't be null, default to 0.0 (trade discount reducing taxable value under Section 2(46))
- taxableAmount NUMERIC(18,2), can't be null (subtotal - discountAmount)
- taxAmount NUMERIC(18,2), can't be null (standard/reduced sales tax)
- furtherTaxAmount NUMERIC(18,2), can't be null, default to 0.0 (Section 3(1A) 4% Further Tax on supplies to unregistered buyers; non-adjustable against input tax)
- extraTaxAmount NUMERIC(18,2), can't be null, default to 0.0 (Section 3(5) Extra Tax where applicable)
- fedAmount NUMERIC(18,2), can't be null, default to 0.0 (Federal Excise Duty payable)
- salesTaxWithheldAmount NUMERIC(18,2), can't be null, default to 0.0 (11th Schedule sales tax withheld at source by registered withholding buyers)
- incomeTaxWithheldAmount NUMERIC(18,2), can't be null, default to 0.0 (Section 153 Income Tax withheld at source by corporate/withholding buyers)
- totalAmount NUMERIC(18,2), can't be null (statutory invoice total: taxableAmount + taxAmount + furtherTaxAmount + extraTaxAmount + fedAmount)
- netPayableAmount NUMERIC(18,2), can't be null (totalAmount - salesTaxWithheldAmount - incomeTaxWithheldAmount; actual cash/credit receivable from customer)
- taxPricingMode enum (TAX_EXCLUSIVE, TAX_INCLUSIVE), can't be null, default to TAX_EXCLUSIVE
- currencyCode string, can't be null, default to PKR
- soldAt datetime, can't be null, defaults to current UTC time; PostgreSQL stores UTC in a timestamp without time zone
- saleStatus enum (COMPLETED, IN_PROGRESS, VOIDED), default to COMPLETED (IN_PROGRESS when this sale is saved as draft)
- totalPaid NUMERIC(18,2), can't be null (buyer paid on the spot, debit sale; compares against netPayableAmount)
- remaining NUMERIC(18,2), can't be null, default to 0.0, (if buyer buys on credit, netPayableAmount - totalPaid)
- customerRegistrationStatusSnapshot enum (REGISTERED, UNREGISTERED), can't be null, default to UNREGISTERED
- customerStrnSnapshot string, can be null
- customerNtnCnicSnapshot string, can be null
- storeRegistrationStatusSnapshot enum (REGISTERED, UNREGISTERED), can't be null
- storeStrnSnapshot string, can be null
- description text, can be null
- draftData JSON, can be null, incomplete item/payment proposals only while IN_PROGRESS; JSON text in SQLite
- totalReturned NUMERIC(18,2), can't be null, default to 0.0, system-managed
- totalRefunded NUMERIC(18,2), can't be null, default to 0.0, system-managed (does not include retained account credit)
- voidReason text, can be null, default to null, required (validated at application level) when saleStatus is set to VOIDED
- voidedAt datetime, can be null, default to null, set when saleStatus is set to VOIDED
- voidedBy UUID, can be null, default to null, references the user who voided the sale

- can have one customer, optional for DEBIT sales, required for CREDIT sales
- have one user, staff member who performed this sale
- have many sale_items, each sale will have at minimum one sale item
- can have many payments; a positive netPayable DEBIT sale has at least one actual receipt, a zero-total sale has none
- can have many ledger_entries, required for nonzero financial effects whenever a customer is attached
- have many stock_movements
- can have many returns
- can have many tax_ledgers (one entry per distinct tax component for reporting and FBR Annexure C)
- totalPaid/remaining describe payments allocated to the original invoice, not the customer's whole-account balance; standalone settlements do not rewrite them
- can have one correctionOfReturnId UUID, optional FK to an immutable return corrected by this compensating sale, same store/type/customer

### 6. sale_items
- productName string, can't be null
- sku string, default to null
- pctCode string, can't be null (snapshot of 8-digit HS/PCT code)
- uoM string, can't be null (snapshot of official FBR UoM description, e.g. "Pieces", "KG", "Liter", "Packs", "40KG")
- quantity NUMERIC(18,2), can't be null (commercial quantity in product's trading unit)
- fbrQuantity NUMERIC(18,2), can't be null (quantity expressed in statutory base unit = quantity * conversionFactor)
- unitPrice NUMERIC(18,2), can't be null (exclusive unit selling price; derived from inclusive quote if quoted inclusive)
- taxMode enum (EXCLUSIVE, INCLUSIVE, NO_SEPARATE_TAX), can't be null, default to EXCLUSIVE
- taxBasis enum (TRANSACTION_VALUE, RETAIL_PRICE, FIXED_RATE_WEIGHT), can't be null, default to TRANSACTION_VALUE
- retailPrice NUMERIC(18,2), can be null (snapshot of Printed Maximum Retail Price MRP for Third Schedule items)
- taxBase NUMERIC(18,2), can't be null (documented tax base: discounted value for transaction value, or retailPrice * quantity for Third Schedule)
- discountAmount NUMERIC(18,2), can't be null, default to 0.0 (allocated share of trade discount)
- taxableAmount NUMERIC(18,2), can't be null (unitPrice * quantity - discountAmount)
- salesTaxRate NUMERIC(18,4), can't be null, default to 0.0 (percentage, e.g. 18.0000 for 18%)
- salesTaxAmount NUMERIC(18,2), can't be null, default to 0.0 (taxBase * salesTaxRate / 100)
- furtherTaxRate NUMERIC(18,4), can't be null, default to 0.0 (4.0000 when customer is unregistered, non-exempt, non-3rd schedule; 0 otherwise)
- furtherTaxAmount NUMERIC(18,2), can't be null, default to 0.0 (taxableAmount * furtherTaxRate / 100)
- extraTaxRate NUMERIC(18,4), can't be null, default to 0.0
- extraTaxAmount NUMERIC(18,2), can't be null, default to 0.0
- fedRate NUMERIC(18,4), can't be null, default to 0.0
- fedAmount NUMERIC(18,2), can't be null, default to 0.0
- salesTaxWithheldRate NUMERIC(18,4), can't be null, default to 0.0
- salesTaxWithheldAmount NUMERIC(18,2), can't be null, default to 0.0
- incomeTaxWithheldRate NUMERIC(18,4), can't be null, default to 0.0
- incomeTaxWithheldAmount NUMERIC(18,2), can't be null, default to 0.0
- totalTaxAmount NUMERIC(18,2), can't be null, default to 0.0 (salesTaxAmount + furtherTaxAmount + extraTaxAmount + fedAmount)
- lineTotal NUMERIC(18,2), can't be null (taxableAmount + totalTaxAmount)
- taxClassification enum (STANDARD_RATED, REDUCED_RATED, ZERO_RATED, EXEMPT, THIRD_SCHEDULE), can't be null, default to STANDARD_RATED
- sroScheduleNo string, can be null (statutory schedule or notification reference)
- taxDetails JSON, can be null (immutable structured breakdown of components, rates, and statutory bases)
- unitCost NUMERIC(18,6), can be null for explicitly unknown historical cost; snapshot at posting, not current product cost
- costOfGoodsSold NUMERIC(18,2), can be null for explicitly unknown historical cost
- costStatus enum (KNOWN, UNKNOWN), can't be null

- have one product, can't be null
- have one sale, can't be null
- have many stock_movements (one original SALE when posted, plus any void reversal; none for drafts)

### 7. payments
- amount NUMERIC(18,2), can't be null, must be > 0
- direction enum (INCOMING, OUTGOING), can't be null (actual money received/paid by the store)
- referenceNumber string, can be null
- description text, can be null
- method enum (CASH, BANK), can't be null (CREDIT is a document type, not actual money movement)
- voided boolean, can't be null, default to false
- voidReason text, voidedAt datetime, voidedBy UUID: nullable, required together when voided
- reversalOfPaymentId UUID, can be null, unique when present; references the original payment for an actual cash/bank reversal
- belongs to store and user, can't be null
- can have one sale, one purchase, or one return; at most one document link on a payment
- can have one customer or one vendor, never both; optional only for anonymous fully paid document transactions
- a standalone settlement requires exactly one customer or vendor
- can have one ledger_entry, required when a customer/vendor is attached
- a recording-error void marks the original; a real refund creates an opposite-direction payment instead of pretending no money moved

- payments proposed on a draft are not posted money movements

### 8. stock_movements
- type enum (SALE, PURCHASE, SALE_RETURN, PURCHASE_RETURN, ADJUSTMENT_IN, ADJUSTMENT_OUT), can't be null
- quantity NUMERIC(18,2), can't be null, must be > 0, always stored positive
- quantityBefore NUMERIC(18,2), can't be null
- quantityAfter NUMERIC(18,2), can't be null
- description text, can't be null
- occurredAt datetime, can't be null, UTC posting time
- unitCost NUMERIC(18,6), can be null only for explicitly unknown historical cost
- valueChange NUMERIC(18,2), signed, can be null only for explicitly unknown historical cost
- inventoryValueBefore, inventoryValueAfter NUMERIC(18,2), nullable only for explicitly unknown historical cost
- averageCostBefore, averageCostAfter NUMERIC(18,6), nullable only for explicitly unknown historical cost
- costStatus enum (KNOWN, UNKNOWN), can't be null
- reversalOfMovementId UUID, can be null, unique when present, references the original movement for a void reversal
- reason enum (OPENING_STOCK, STOCKTAKE, DAMAGE, LOSS, OTHER), can be null, required for manual adjustments
- have one sale or one purchase, can be null, mutually exclusive; retained on void reversals
- belongs to store, or have one store, can't be null
- can have one sale_item or one purchase_item matching its source document
- can have one return_item, required for an actual SALE_RETURN/PURCHASE_RETURN, null for void reversals
- have one user, can't be null
- belongs to product, can't be null in any case
- SALE/PURCHASE_RETURN/ADJUSTMENT_OUT decrease stock; PURCHASE/SALE_RETURN/ADJUSTMENT_IN increase stock
- manual ADJUSTMENT_IN/ADJUSTMENT_OUT have no sale, purchase, return, payment, or ledger effects
- original posted SALE/PURCHASE movements are unique per source item; one void reversal per original movement
- legacy STOCK_IN without a supplier invoice becomes ADJUSTMENT_IN with its original description, not a fabricated purchase

### 9. store_settings
- invoicePrefix string, can't be null, default to ""
- invoiceNumberStart integer, can't be null, default to 1
- nextInvoiceNumber integer, can't be null
- receiptFooter string, can't be null, default to ""
- purchaseInvoicePrefix string, can't be null, default to "PUR-"
- purchaseInvoiceNumberStart integer, can't be null, default to 1
- nextPurchaseInvoiceNumber integer, can't be null, default to 1
- returnInvoicePrefix string, can't be null, default to "RET-"
- nextReturnInvoiceNumber integer, can't be null, default to 1
- costingMethod enum (MOVING_WEIGHTED_AVERAGE), can't be null, not editable after stock activity begins

- have one store, can't be null

### 10. customers
- name string, can't be null, unique per store
- phoneNumber string, can be null, default to null, unique globally
- ntn string, can be null, default to null
- strn string, can be null, default to null (separate from ntn; required when salesTaxRegistrationStatus = REGISTERED)
- salesTaxRegistrationStatus enum (REGISTERED, UNREGISTERED), can't be null, default to UNREGISTERED (determines whether standard sales tax or standard + 4% further tax applies)
- cnic string, can be null, default to null (13 digits without dashes, or standard XXXXX-XXXXXXX-X format; required for unregistered wholesale buyers under FBR rules)
- buyerType enum (BUSINESS, END_CONSUMER), can't be null, default to BUSINESS (supplies to retail end consumers are exempt from Further Tax under Section 3(1A))
- isWithholdingAgent boolean, can't be null, default to false (government entities, autonomous bodies, listed companies that withhold sales tax under 11th Schedule and income tax under Section 153)
- atlStatus enum (ACTIVE, INACTIVE), can't be null, default to ACTIVE (Active Taxpayer List status for Section 153 WHT rate determination: e.g. 5.5% ATL vs 11% non-ATL)
- address text, can be null, default to null
- provinceCode string, can't be null, default to "PB" (PB, SD, KP, BA, ICT)
- accountBalance NUMERIC(18,2), can have sign, default to 0.0
- status enum (ACTIVE, IN_ACTIVE), can't be null, default to ACTIVE (soft-deleted/deactivated customers are hidden from default listing and can't be attached to new sales, but stay intact for historical sales/ledger)

- belongs to a store, can't be null
- have many sales
- have many ledger_entries
- can have many payments and returns; these references also prevent hard delete

Customer.balance > 0  → Customer owes Store
Customer.balance < 0  → Store owes Customer
Customer.balance = 0  → Settled

Display: "Customer owes you Rs X", "You owe customer Rs X", or "Settled".

### 11. ledger_entries
- direction enum (DEBIT, CREDIT), can't be null
- amount NUMERIC(18,2), can't be null, must be > 0; zero-value financial effects create no ledger row
- type enum (SALE, PURCHASE, PAYMENT, SALE_RETURN, PURCHASE_RETURN, ADJUSTMENT), can't be null
- reference_number string, can be null, default to null
- description string, can be null, default to null
- voided boolean, can't be null, default to false (set true only on an original `PAYMENT` entry that has been reversed; `ADJUSTMENT`/reversal entries themselves are never voided again)
- voidReason text, can be null, default to null, required (validated at application level) when `voided` is set to true
- voidedAt datetime, can be null, default to null, set when `voided` is set to true
- voidedBy UUID, can be null, default to null, references the user who voided the entry
- reversalOfEntryId UUID, can be null, unique when present; references the original entry being reversed
- occurredAt datetime, can't be null, UTC posting time
- belongs to store and user, can't be null

- belongs to exactly one customer or vendor: customer_id/vendor_id nullable individually, exactly one non-null; real FKs, not an unvalidated polymorphic party ID
- can have one sale or one purchase, mutually exclusive; SALE requires sale/customer and PURCHASE requires purchase/vendor
- can have one return, required for SALE_RETURN/PURCHASE_RETURN; original document link is retained
- can have one payment, required for PAYMENT; one original PAYMENT ledger entry per payment
- ADJUSTMENT reversals preserve the original party/document/payment links and reference reversalOfEntryId
- document links must match the party and store; all financial fields and links are immutable in bulk uploads
- standalone settlements are not allocated to an invoice; invoice remaining and account balance are separate concepts
- legacy RETURN entries require provenance review before mapping to SALE_RETURN; do not infer original items or amounts from descriptions

### 12. tax_categories
- Global reference table (system-wide, not store scoped; managed exclusively by GLOBAL_ADMIN or official FBR reference migrations). Defines statutory tax categories (Standard 18%, Reduced 8th Schedule, Zero-Rated 5th Schedule, Exempt 6th Schedule, Provincial Services). Read-only for store owners and cashiers.
- name string, can't be null, globally unique
- symbol string, can be null, globally unique
- rate NUMERIC(18,4), can't be null (e.g. 18.0000 for 18% standard GST, 4.0000 for Further Tax)
- calculationType string, can't be null
- taxType enum (SALES_TAX, FURTHER_TAX, EXTRA_TAX, FED, PROVINCIAL_SALES_TAX, SALES_TAX_WITHHOLDING, INCOME_TAX_WITHHOLDING), can't be null, default to SALES_TAX
- scope enum (FEDERAL_FBR, PUNJAB_PRA, SINDH_SRB, KP_KPRA, BALOCHISTAN_BRA), can't be null, default to FEDERAL_FBR
- appliesToUnregisteredOnly boolean, can't be null, default to false
- appliesToWithholdingAgentsOnly boolean, can't be null, default to false
- isExempt boolean, can't be null, default to false
- isActive boolean, can't be null, default to true
- effectiveFrom date, can be null
- effectiveTo date, can be null

- can have many products (stores select from these global categories when configuring products)

### 13. pos_info
- Existing single global row (not store scoped) holding nonsecret POS/software identity; synced read-only to provisioned devices via PowerSync and served by `GET /api/pos-info` to any authenticated user, including users without a store
- pos_id, pos_name, registration_number, software_name, software_version, vendor_name, vendor_ntn: all nullable strings. This documents existing legacy storage only; it is outside the new FBR DI setup, readiness and payload contract
- is_active boolean, can't be null
- date_created, last_updated timestamptz
- No token/secret fields, public write endpoints, or accepted upload mutations. Existing global admin provisioning is unrelated to store FBR activation
- See [FBR design](./fbr-integration-plan.md) for backend-owned current DI reporting, official sources, delayed offline upload, and taxpayer/environment credential separation

### 14. vendors
- name string, can't be null, unique per store
- phoneNumber string, can be null, default to null, unique globally within vendors when provided (mirrors the existing customer rule; separate from customer phone uniqueness)
- ntn string, can be null, default to null
- strn string, can be null, default to null; required for REGISTERED status
- salesTaxRegistrationStatus enum (REGISTERED, UNREGISTERED), can't be null, default to UNREGISTERED
- atlStatus enum (ACTIVE, INACTIVE), can't be null, default to ACTIVE (determines Section 153 WHT deduction rate when paying vendor)
- vendorType enum (MANUFACTURER, DISTRIBUTOR, WHOLESALER, IMPORTER, SERVICE_PROVIDER), can't be null, default to DISTRIBUTOR
- provinceCode string, can't be null, default to "PB"
- address text, can be null, default to null
- accountBalance NUMERIC(18,2), signed, can't be null, default to 0.0
- status enum (ACTIVE, IN_ACTIVE), can't be null, default to ACTIVE

- belongs to store, can't be null
- can have many purchases, payments, returns, and ledger_entries
- hard delete only with zero balance and no document/payment/ledger history; otherwise retain history and deactivate under the same rules as customers

Vendor.balance > 0 → Vendor owes Store → "Vendor owes you Rs X"
Vendor.balance < 0 → Store owes Vendor → "You owe vendor Rs X"
Vendor.balance = 0 → Settled

### 15. purchases
- invoiceNumber string, can't be null when posted, unique per store, system-generated internal purchase number; draft has no posted number
- supplierInvoiceNumber string, can be null, default to null (supplier's reference, not the internal sequence)
- supplierInvoiceDate date, can be null, default to null
- purchasedAt datetime, null on draft, required UTC posting time on completion; supplier invoice date does not reorder valuation history
- purchaseType enum (DEBIT, CREDIT), can't be null (DEBIT = paid in full now; CREDIT = some/all due)
- purchaseStatus enum (COMPLETED, IN_PROGRESS, VOIDED), can't be null, default to COMPLETED
- subtotal, discountAmount, taxableAmount, taxAmount, totalAmount NUMERIC(18,2), can't be null; discountAmount defaults to 0.0
- freightAmount, handlingAmount NUMERIC(18,2), can't be null, default to 0.0; these are non-recoverable acquisition charges included in supplier payable in this version
- recoverableTaxAmount, nonRecoverableTaxAmount NUMERIC(18,2), can't be null, default to 0.0
- totalPaid, remaining NUMERIC(18,2), can't be null, remaining defaults to 0.0
- totalReturned, totalRefunded NUMERIC(18,2), can't be null, default to 0.0
- currencyCode string, can't be null, default to PKR
- vendorName, vendorNtn, vendorStrn, vendorAddress string snapshots, can be null for an anonymous purchase
- vendorTaxRegistrationStatus enum (REGISTERED, UNREGISTERED), can't be null, invoice-time snapshot
- storeTaxRegistrationStatus enum (REGISTERED, UNREGISTERED), can't be null, invoice-time snapshot
- storeStrn string, can be null, required snapshot for recoverable treatment
- description text, can be null
- draftData JSON, can be null, incomplete item/payment proposals only while IN_PROGRESS; JSON text in SQLite
- voidReason text, voidedAt datetime, voidedBy UUID: nullable, required together when VOIDED

- belongs to store and user, can't be null
- can have one vendor, required for CREDIT, optional for DEBIT; selected vendor must be ACTIVE on a new purchase
- have many purchase_items, at least one for posting
- can have many payments, ledger_entries, stock_movements, and returns
- no stock, cost, payment, or ledger effects for drafts; completed financial fields are immutable
- (store, vendor, supplierInvoiceNumber) unique when vendor and nonblank supplierInvoiceNumber are present, including voided purchases
- can have one correctionOfReturnId UUID, optional FK to an immutable return corrected by this compensating purchase, same store/type/vendor

### 16. purchase_items
- productName string, can't be null; sku string, can be null; invoice-time snapshots
- quantity NUMERIC(18,2), can't be null, must be > 0
- unitPrice NUMERIC(18,6), can't be null, must be >= 0, supplier's quoted unit price before line discount; inclusive/exclusive meaning is snapshotted below
- taxMode enum (EXCLUSIVE, INCLUSIVE, NO_SEPARATE_TAX), can't be null
- taxBasis enum (TRANSACTION_VALUE, RETAIL_PRICE, OTHER_DOCUMENTED), can't be null
- taxRate NUMERIC(18,6), can be null for explicit invoice tax; percentage, e.g. 18 means 18%
- includedTaxAmount NUMERIC(18,2), can be null, documented tax embedded in the pre-discount inclusive quote; distinct from final discounted taxAmount
- taxBase NUMERIC(18,2), can't be null, documented base (not necessarily the discounted purchase value for retail-price goods)
- taxDetails JSON, can be null; immutable invoice tax components/evidence, stored as JSON text in SQLite
- discountAmount NUMERIC(18,2), can't be null, allocated share expressed on an exclusive basis after inclusive-price extraction
- taxableAmount, taxAmount, lineTotal NUMERIC(18,2), can't be null
- inputTaxTreatment enum (NON_RECOVERABLE, RECOVERABLE, PARTIALLY_RECOVERABLE), can't be null, default to NON_RECOVERABLE
- recoverableTaxAmount, nonRecoverableTaxAmount NUMERIC(18,2), can't be null, default to 0.0
- taxTreatmentReason text, can be null, required for any recoverable treatment
- freightAllocation, handlingAllocation NUMERIC(18,2), can't be null, default to 0.0
- inventoryCost NUMERIC(18,2), can't be null (discounted exclusive value + non-recoverable tax + freight/handling allocations)
- unitCost NUMERIC(18,6), can't be null (inventoryCost / quantity)

- belongs to product and purchase, can't be null, same store
- product unique per purchase, matching sale duplicate-product rules
- have many stock_movements, one original PURCHASE when posted; none for drafts
- can have many return_items

### 17. returns
- invoiceNumber string, can't be null, unique per store, internal return sequence
- type enum (SALE_RETURN, PURCHASE_RETURN), can't be null
- returnedAt datetime, can't be null, UTC posting time
- reason text, can't be null, not blank
- originalInvoiceDate date, can't be null (statutory requirement under Sales Tax Rules Chapter III: debit/credit notes must link original tax invoice date)
- originalFbrInvoiceNumber string, can be null (reference to original FBR digital invoice identifier)
- taxableAmount, taxAmount, totalAmount NUMERIC(18,2), can't be null; positive amounts credited/reversed against the original document
- furtherTaxReversal NUMERIC(18,2), can't be null, default to 0.0 (Section 3(1A) Further Tax reversed)
- extraTaxReversal NUMERIC(18,2), can't be null, default to 0.0
- fedReversal NUMERIC(18,2), can't be null, default to 0.0
- salesTaxWithheldReversal NUMERIC(18,2), can't be null, default to 0.0
- incomeTaxWithheldReversal NUMERIC(18,2), can't be null, default to 0.0
- netRefundOrCreditAmount NUMERIC(18,2), can't be null (totalAmount - salesTaxWithheldReversal - incomeTaxWithheldReversal; net amount refunded or credited to customer/vendor)
- recoverableTaxReversal NUMERIC(18,2), can't be null, default to 0.0 (purchase return only)
- inventoryCost NUMERIC(18,2), can be null only for explicitly unknown historical costs
- costVariance NUMERIC(18,2), can be null only for explicitly unknown historical costs
- settlementType enum (ACCOUNT_CREDIT, IMMEDIATE_SETTLEMENT, MIXED), can't be null
- settlementAmount NUMERIC(18,2), can't be null, default to 0.0
- currencyCode string, can't be null, default to PKR
- supplierCreditNoteNumber string, can be null, purchase returns only

- belongs to store and user, can't be null
- belongs to exactly one original sale or purchase matching type, must be COMPLETED
- has the original customer/vendor, can be null only for an anonymous original document with immediate full settlement
- have many return_items, at least one
- can have many payments, ledger_entries, and tax_ledgers
- returns must occur within statutory time window (180 days from original invoice date under Section 9 / Sales Tax Rules, unless condoned by FBR Commissioner)
- immutable after posting; correction uses a separately referenced compensating sale/purchase, not deletion or reusing return allowance

### 18. return_items
- quantity NUMERIC(18,2), can't be null, must be > 0
- productName, sku invoice snapshots; name required
- taxableAmount, taxAmount, lineTotal NUMERIC(18,2), can't be null, original discounted/taxed amounts allocated to returned quantity
- salesTaxReversal NUMERIC(18,2), can't be null, default to 0.0
- furtherTaxReversal NUMERIC(18,2), can't be null, default to 0.0
- extraTaxReversal NUMERIC(18,2), can't be null, default to 0.0
- fedReversal NUMERIC(18,2), can't be null, default to 0.0
- totalTaxReversal NUMERIC(18,2), can't be null, default to 0.0
- recoverableTaxReversal NUMERIC(18,2), can't be null, default to 0.0
- restock boolean, can't be null (SALE_RETURN may be false for damaged goods; PURCHASE_RETURN always false because goods leave the store)
- unitCost NUMERIC(18,6), inventoryCost NUMERIC(18,2), can be null only for unknown historical cost
- costVariance NUMERIC(18,2), can be null only for unknown historical cost (difference between original acquisition-cost credit and carrying value removed on a purchase return)
- for non-restocked sale returns inventoryCost is zero (no COGS reversal); known-cost sale returns have costVariance zero

- belongs to return and product, can't be null
- belongs to exactly one original sale_item or purchase_item, matching return type and product
- original item unique per return
- can have one stock_movement: SALE_RETURN only when restock = true; PURCHASE_RETURN always
- cumulative return quantity must not exceed original item quantity; financial/tax allocations must not exceed original amounts

### 19. inventory_cost_adjustments
- occurredAt datetime, can't be null
- reason text, can't be null, required
- quantitySnapshot NUMERIC(18,2), can't be null, current stock quantity, unchanged by this operation
- inventoryValueBefore NUMERIC(18,2), can be null for unknown history
- inventoryValueAfter NUMERIC(18,2), can't be null, must be >= 0
- averageCostBefore NUMERIC(18,6), can be null
- averageCostAfter NUMERIC(18,6), can't be null
- belongs to product, store, and user, can't be null; OWNER only
- append-only opening-valuation/correction audit, not a stock movement, payment, or party-ledger adjustment
- does not rewrite historical sale costs or make previously unknown profit known

### 20. sync_transactions
- id UUID, terminal-generated business operation ID, stable across retries
- store_id, user_id, terminal_id UUID, can't be null
- sequenceNumber integer, can't be null, monotonically increasing per terminal, unique per store/terminal
- operationType string, can't be null (e.g. POST_PURCHASE, POST_RETURN, VOID_SALE, PARTY_PAYMENT)
- payloadHash string, can't be null, backend-computed canonical payload hash
- appliedAt datetime, can't be null, backend receipt time
- backend receipt/idempotency record committed atomically with every row of the operation; same ID/same payload is acknowledged without reapplying, same ID/different payload is rejected
- offline queue/upload status is local metadata, not a replicated business receipt; failed operations remain visible and retryable
- each business effect row carries operationId UUID referencing its applied transaction on the backend; originals and reversals have different operation IDs
- strict per-terminal upload order; no partial operation acceptance or independent last-write-wins updates of product/account aggregates

## Planned FBR extensions

The following are implementation contracts, not existing migrations. Full columns, checks, relationships, permissions and algorithms are in [FBR integration design, section 5](./fbr-integration-plan.md#5-data-model-and-ownership), with a [field-by-field POS-language dictionary](./fbr-integration-plan.md#58-tablefield-dictionary-in-pos-terms). Reuse vendors, purchases, shared returns and sync_transactions above. Backend is the sole FBR sender/canonical audit writer; desktop uploads immutable intents/commands and downloads allowlisted status/ID/diagnostic projections. Raw FBR requests/responses remain backend PostgreSQL only, with no frontend API/export or PowerSync replication in V1.

### 21. store_fbr_settings
- id/store_id use the store UUID; one current row per store
- registration_status UNREGISTERED/REGISTERED, reporting_enabled default false; registration and reporting are separate from legal sales-tax/STRN status
- environment SANDBOX/PRODUCTION, integration_provider, business_activity/sector/onboarding_status, assigned_scenario_ids, seller_province_code, nullable default_sale_type_id/default_customer_id; config_version, dispatch_generation, last_disable_config_version and timestamps
- readiness_checks_json holds safe typed completion/check times and validated config/profile versions, invalidated by relevant setup changes; no raw bodies/secrets. Resumable [FBR onboarding](./fbr-integration-plan.md#35-required-data-and-fbr-onboarding) derives completion from persisted requirements, not only a browser step number
- Reuse store legal identity/STRN; no secret columns and no settings-history/audit table
- Owner edits public toggle/defaults offline; backend validates ownership/version/constraints. Onboarding/certification/readiness/dispatch_generation are server-controlled, not client-editable claims. Each posted intent freezes public settings
- All credentials stay backend-only, not in this table/SQLite/PowerSync. No global POS metadata/setup dependency

### 22. product_fbr_mappings and fbr_reference_data
- Product/store-specific HS, UoM/sale-type/rate/SRO selectors and structured tax profile, versioned and snapshotted at posting; current DI sends exact reference descriptions for rate/UoM/saleType, not numeric selector IDs
- Reference data includes provinces/document types and date/type/province/HS-dependent context; keyed by scope/profile/kind/code/context/version, with fetched/effective dates
- Backend reference refresh writes scoped cache/audited exchanges; admin global baseline is read-only. Both download read-only and support offline checkout without network lookups
- HS code can be shared across products; global units must not be overwritten by store-specific mappings

### 23. fbr_reporting_intents and fbr_documents
- Immutable intent written in local posting transaction and uploaded with the whole financial operation: source/snapshot/hash/schema version, posting config/version/generation, environment/account, origin actor/terminal and operation ID
- Backend validates against source and creates canonical document with deterministic identity; client cannot mutate canonical status/audit. UI merges pending intent with downloaded canonical projection
- Exactly one sale, purchase or shared return FK, matching source_kind SALE/PURCHASE/SALE_RETURN/PURCHASE_RETURN/SALE_VOID/PURCHASE_VOID
- Original-document self FK for adjustments/reversals; same-store relationships and per-source/kind uniqueness
- Origin terminal/actor, immutable source/config snapshot and hash, contract/snapshot version, frozen eligibility, current state/version, nullable string FBR ID/timestamps
- Excluded posted documents retain NOT_REGISTERED or REPORTING_OFF; historical records are LEGACY_NOT_EVALUATED, never automatically queued
- Ordinary vendor purchases/purchase returns/voids are EVIDENCE_ONLY, not our outbound invoices. Special purchase profiles require separate certification. Freeze taxpayer/environment; sandbox acceptance is never production acceptance
- Sales/purchases/returns expose backend-controlled fbr_status/fbr_invoice_id summaries; read-only client projection, not a client aggregate write or financial-version change. Original/reversal IDs remain distinct
- Supplier-issued invoice/adjustment IDs use separate supplier_fbr_invoice_id/supplier_adjustment_fbr_id/evidence-source/verification-status fields; RECORDED_UNVERIFIED is not our ACCEPTED

### 24. fbr_request_revisions
- Backend-created immutable exact sanitized serialized request body/hash plus fiscal metadata, profile/mapper/reference versions, frozen account/environment, document/revision, actor/reason/time; backend PG only, never downloaded/exposed
- Correction creates a new revision, never overwrites an old payload or changes posted financial data

### 25. fbr_attempts and fbr_attempt_results
- Backend-only writer: insert attempt start with revision/target/actor/worker/job/command/number/time before HTTP; never accept client-uploaded attempt/results
- At most one immutable result per attempt: HTTP status, exact received body, sanitized response headers, transport certainty/error, normalized outcome/errors/ID/timestamps and per-item status/issued ID linked to source-line ordinal
- Missing result after crash means outcome unknown, not safe retry; no response NULL differs from received empty body
- Current success uses invoiceNumber plus consistent top-level/item validationResponse, never old result or only a top-level code

### 26. fbr_document_events, fbr_submission_jobs and fbr_action_commands
- Backend-written append-only state/reconciliation events with sequence/actor/worker/attempt/revision/command/reason/evidence/time; only allowlisted status timeline downloads, never internal evidence
- Backend-only durable jobs have unique initial intent or manual command, one active job/document, state/generation/version and claim/attempt references; no retry/backoff scheduling or desktop dispatch table
- Runner may recover never-started PENDING work for its first attempt. Durable STARTED without result becomes unknown and never automatically resends
- Client-created immutable action commands have stable UUID/hash/action/expected document version/target attempt/payload/actor/sequence; server receipts distinguish queued/accepted/stale/rejected/completed
- Duplicate upload/action same ID/content returns existing receipt/job. Distinct retries against same version cannot both execute. Off/re-enable pauses old-generation work until explicit user Send
- Fiscal-managed void requires online server reservation tied to document/version/actor/business operation before local business effects; reservation blocks conflicting dispatch until consumed/explicitly resolved, never auto-expires into resend
- Raw audit/internal event evidence is backend PG only, not accessible through app endpoints/export or PowerSync for any role. Only safe status timeline/command receipts download
- VOID_PREPARE reservation identity/document version/operation/status are durable server-owned command receipt fields; no separate reservation table in V1

### 27. fbr_api_exchanges and fbr_api_exchange_results
- Backend separately audits explicit reference refresh, validation-only and any verified registration check; every actual exchange persists start before I/O and append-only result afterward, both backend PG only
- Store/environment/actor, operation kind, optional document/revision FK, exact nonsecret request/context, raw response/status/error/transport certainty/timestamps
- References need no document link; validate-only never sets an invoice's ACCEPTED state or FBR ID. Do not use validation as lookup/deduplication

### 28. fbr_credential_bindings (backend-only restricted storage)
- Store/taxpayer/environment binding, opaque vault/encrypted-secret reference/key version, active state/timestamps; unique active account/environment binding
- Central provisioning/rotation, no POS customer entry/readback endpoint in V1; backend resolves taxpayer/environment bearer credentials
- Secret values/refs and jobs/claims never enter SQLite/PowerSync/public DTO. Secret values never enter audit; restricted internal attempts may retain binding/version references only. Remove SELECT/default grants for secret/raw-audit tables from replication role and exclude them from publication; query omission alone is not protection

### 29. tax_rules
- Global reference table (system-wide, not store scoped; managed exclusively by GLOBAL_ADMIN or official FBR reference migrations). Versioned statutory tax rules and rates configured per tax authority, taxpayer category, and transaction type; ensures tax calculations are never hardcoded and remain historically accurate across Finance Acts and SRO revisions. Stores cannot create arbitrary tax rules.
- id UUID, can't be null
- code string, can't be null, globally unique (e.g. "GST_STD_18", "FURTHER_TAX_4", "EXTRA_TAX_2", "WHT_GOODS_CO_ATL_5_5", "WHT_GOODS_CO_NON_ATL_11", "FED_BEVERAGES_20")
- name string, can't be null
- taxType enum (SALES_TAX, FURTHER_TAX, EXTRA_TAX, FED, PROVINCIAL_SALES_TAX, SALES_TAX_WITHHOLDING, INCOME_TAX_WITHHOLDING), can't be null
- rate NUMERIC(18,4), can't be null (e.g. 18.0000 for standard GST, 4.0000 for Further Tax, 5.5000 for Section 153 WHT)
- calculationBasis enum (VALUE, RETAIL_PRICE, QUANTITY), can't be null, default to VALUE
- appliesToUnregisteredOnly boolean, can't be null, default to false (true for Further Tax under Section 3(1A))
- appliesToWithholdingAgentsOnly boolean, can't be null, default to false (true for 11th Schedule / Section 153 WHT)
- taxpayerCategory enum (INDIVIDUAL, AOP, COMPANY, ALL), can't be null, default to ALL
- effectiveFrom date, can't be null
- effectiveTo date, can be null (null indicates currently effective)
- sroReference string, can be null (e.g. "Sales Tax Act 1990 s. 3(1A)", "Finance Act 2024", "ITO 2001 s. 153(1)(a)")
- jurisdiction enum (FEDERAL_FBR, PUNJAB_PRA, SINDH_SRB, KP_KPRA, BALOCHISTAN_BRA), can't be null, default to FEDERAL_FBR
- isDefault boolean, can't be null, default to false
- dateCreated, lastUpdated timestamptz

### 30. tax_ledgers
- Append-only transactional tax subledger powering FBR Annexure C (Sales Register), Annexure A (Purchase Register), Withholding Statements, and Monthly Sales Tax Return Reconciliation (Sales Tax Act 1990, Section 22 and Chapter III of Sales Tax Rules 2006).
- id UUID, terminal or backend generated
- store_id UUID, can't be null
- taxPeriod string, can't be null (format "YYYY-MM", e.g. "2026-10", statutory monthly reporting period)
- transactionType enum (SALE, PURCHASE, SALE_RETURN, PURCHASE_RETURN, VOID_SALE, VOID_PURCHASE), can't be null
- direction enum (OUTPUT, INPUT), can't be null (OUTPUT = sales tax liability collected from buyers; INPUT = purchase tax paid to suppliers)
- documentId UUID, can't be null (references the parent sale, purchase, or return)
- documentItemId UUID, can be null (references sale_item, purchase_item, or return_item)
- invoiceNumber string, can't be null (internal sequence or supplier reference)
- partyType enum (CUSTOMER, VENDOR, ANONYMOUS), can't be null
- partyId UUID, can be null (FK to customer or vendor)
- partyName string, can be null (snapshot of counterparty name)
- partyNtn string, can be null (snapshot of NTN)
- partyStrn string, can be null (snapshot of STRN)
- partyCnic string, can be null (snapshot of CNIC for unregistered buyers)
- partyRegistrationStatus enum (REGISTERED, UNREGISTERED), can't be null
- taxType enum (SALES_TAX, FURTHER_TAX, EXTRA_TAX, FED, PROVINCIAL_SALES_TAX, SALES_TAX_WITHHELD, INCOME_TAX_WITHHELD), can't be null
- taxRate NUMERIC(18,4), can't be null
- taxableBase NUMERIC(18,2), can't be null (positive for purchases/sales, negative for returns/reversals)
- taxAmount NUMERIC(18,2), can't be null (signed: positive for debit/credit liability, negative for return/reversal)
- isRecoverable boolean, can't be null, default to true (for input tax: false if inadmissible under Section 8)
- isInadmissible boolean, can't be null, default to false (flagged when supplier is unregistered, goods are exempt, or Section 73 banking channel is violated)
- inadmissibleReason text, can be null
- reversalOfTaxEntryId UUID, can be null, unique when present (references the original tax ledger row on void or return)
- occurredAt datetime, can't be null, UTC timestamp
- dateCreated, lastUpdated timestamptz

- indexed by (store_id, taxPeriod, taxType, direction) and (documentId) for fast tax return generation

### 31. System Reference & Seeding Data Catalogue

This section documents all statutory system reference data, global lookup catalogues, and environment baseline seeds required for `sastaPos` to operate in strict compliance with the Pakistan Sales Tax Act 1990, Sales Tax Rules 2006, Income Tax Ordinance 2001, and the FBR Digital Invoicing API Specification (PRAL v1.12).

#### 31.1 Statutory Units of Measure (`units_of_measures`)
Every point-of-sale terminal and invoice reported to the FBR Digital Invoicing API (`POST /pdi/v1/api/DigitalInvoicing/PostInvoiceData_v1`) must declare item quantity in one of the 30 statutory units of measure defined in PRAL Technical Specification Section 4.3. Any submission with an unapproved UoM or mismatching HS/PCT code is rejected by the gateway.

In wholesale trading, goods are purchased, stored, and billed in bulk packaging units (e.g. cartons, crates, bags, tins). To provide frictionless wholesale cashier operations while maintaining strict FBR compliance, `sastaPos` maintains two tiers of units of measure:
1. **Statutory Base Units (`isFbrStandard = true`, `baseUnitId = null`, `conversionFactor = 1.000000`)**: The official 30 FBR units.
2. **Wholesale Packaging Units (`isFbrStandard = false`, `baseUnitId` FK to base unit, `conversionFactor` > 0)**: Commercial packaging units that automatically convert to the statutory base unit for FBR wire transmission (`fbrQuantity = quantity * conversionFactor`).

##### Statutory FBR Base Units (30 Items)
| Code (`code`) | Name (`name`) | FBR UoM Code (`fbrUomCode`) | FBR Description (`fbrUomDescription`) | Allows Fraction (`allowsFraction`) | Description / Standard Usage |
|:---|:---|:---|:---|:---:|:---|
| `mt` | Metric Ton | `U1000003` | `MT` | true | Heavy bulk goods, raw steel, grain bulk |
| `set` | Set | `U1000005` | `SET` | false | Multi-piece packaged sets |
| `kwh` | Kilowatt Hour | `U1000006` | `KWH` | true | Energy / utility billable units |
| `40kg` | Maund (40 KG) | `U1000008` | `40KG` | true | Traditional wholesale grain, cotton, sugar man/maund |
| `l` | Liter | `U1000009` | `Liter` | true | Cooking oil, milk, beverages, liquid detergents |
| `sq_yd` | Square Yard | `U1000011` | `Sq Yard` | true | Wholesale fabric, carpet, tiling |
| `bag` | Bag (Bori) | `U1000012` | `Bag` | true | Standard grain/cement/flour bori |
| `kg` | Kilogram | `U1000013` | `KG` | true | Bulk dry groceries, pulses, spices, meat |
| `mmbtu` | MMBTU | `U1000046` | `MMBTU` | true | Natural gas volume |
| `m` | Meter | `U1000048` | `Meter` | true | Textile cloth, pipes, cables |
| `carat` | Carat | `U1000053` | `Carat` | true | Gems and precious metals |
| `m3` | Cubic Metre | `U1000055` | `Cubic Metre` | true | Bulk timber, liquid gas, construction sand |
| `dz` | Dozen | `U1000057` | `Dozen` | false | Farm eggs, glassware, retail bundles |
| `g` | Gram | `U1000059` | `Gram` | true | Saffron, high-value spices, tea samples |
| `gal` | Gallon | `U1000061` | `Gallon` | true | Industrial paints, bulk liquids |
| `alt_kg` | Kilogram (Alt) | `U1000063` | `Kilogram` | true | Secondary statutory KG descriptor |
| `lb` | Pound | `U1000065` | `Pound` | true | Bakery, imported flour/butter |
| `log` | Timber Logs | `U1000067` | `Timber Logs` | false | Forestry timber |
| `pcs` | Pieces | `U1000069` | `Pieces` | false | Individual packaged FMCG, soaps, bottles, stationery |
| `pack` | Packs | `U1000071` | `Packs` | false | Pre-packaged manufacturer cartons/pouches |
| `pair` | Pair | `U1000073` | `Pair` | false | Footwear, industrial gloves |
| `sq_ft` | Square Foot | `U1000075` | `Square Foot` | true | Flooring, glass panels, leather |
| `sq_m` | Square Metre | `U1000077` | `Square Metre` | true | Commercial sheet flooring |
| `k_unit` | Thousand Unit | `U1000079` | `Thousand Unit` | false | Matches, plastic bags, wholesale disposable cups |
| `mw` | Megawatt | `U1000081` | `Mega Watt` | true | Power generation contracts |
| `ft` | Foot | `U1000083` | `Foot` | true | Rope, electrical wire, aluminum framing |
| `bbl` | Barrels | `U1000085` | `Barrels` | true | Lubricant oils, fuel drums |
| `num` | Number | `U1000087` | `Number` | false | Count of discrete items |
| `bl` | Bill of Lading | `U1000004` | `Bill of lading` | false | Freight cargo tracking |
| `other` | Others | `U1000088` | `Others` | true | Fallback unclassified wholesale goods |

##### Commercial Wholesale Packaging Units Seed
| Code (`code`) | Name (`name`) | Base Unit Code (`baseUnit`) | Conversion Factor (`conversionFactor`) | FBR Wire Unit Reported | Standard Commercial Use |
|:---|:---|:---|:---:|:---|:---|
| `ctn-24` | Carton of 24 | `pcs` (`U1000069`) | 24.000000 | `Pieces` | FMCG Soaps, Shampoos, Toothpaste cases |
| `ctn-12` | Carton of 12 | `pcs` (`U1000069`) | 12.000000 | `Pieces` | Biscuits family packs, Jam bottles |
| `ctn-48` | Carton of 48 | `pcs` (`U1000069`) | 48.000000 | `Pieces` | Confectionery, matchboxes, small spices |
| `ctn-36` | Carton of 36 | `pcs` (`U1000069`) | 36.000000 | `Pieces` | Packaged snacks, tea sachets |
| `tin-16l` | Ghee/Oil Tin 16L | `l` (`U1000009`) | 16.000000 | `Liter` | Commercial wholesale cooking oil tin |
| `tin-5l` | Cooking Oil Tin 5L| `l` (`U1000009`) | 5.000000 | `Liter` | Medium cooking oil tin |
| `bag-50kg`| Grain/Sugar Bag 50KG| `kg` (`U1000013`) | 50.000000 | `KG` | Standard wholesale sugar, rice, daal bori |
| `bag-20kg`| Atta Bag 20KG | `kg` (`U1000013`) | 20.000000 | `KG` | Standard wholesale flour sack |
| `bag-10kg`| Atta Bag 10KG | `kg` (`U1000013`) | 10.000000 | `KG` | Retail consumer flour sack |
| `crate-24`| Crate of 24 | `pcs` (`U1000069`) | 24.000000 | `Pieces` | Glass soda beverage crates |
| `box-6` | Box of 6 Packs | `pack` (`U1000071`) | 6.000000 | `Packs` | Tea wholesale master cartons |

---

#### 31.2 Global Statutory Tax Categories (`tax_categories`)
Tax categories represent the statutory schedules and tax rates enacted under the Sales Tax Act 1990, Federal Excise Act 2005, and Provincial Sales Tax on Services Acts. All statutory rows have `store_id = NULL` (global scope), `is_active = true`, and are synchronized read-only to all POS devices.

| Code (`code`) | Name (`name`) | Rate (%) | Calculation Type | Is Exempt | Statutory Reference | Description |
|:---|:---|:---:|:---:|:---:|:---|:---|
| `GST18` | Standard Sales Tax (GST 18%) | 18.0 | `PERCENTAGE` | false | STA 1990 s. 3(1) | Standard rate on taxable supplies of goods |
| `THIRD_SCHED` | Third Schedule MRP Goods (18%) | 18.0 | `PERCENTAGE` | false | STA 1990 s. 3(2)(a) | FMCG retail items taxed on printed Retail Price (MRP) |
| `EIGHTH_SCHED_1` | 8th Schedule Reduced Rate (1%) | 1.0 | `PERCENTAGE` | false | STA 1990 8th Sched T-I | Concessional fertilizer/agricultural inputs |
| `EIGHTH_SCHED_10` | 8th Schedule Reduced Rate (10%) | 10.0 | `PERCENTAGE` | false | STA 1990 8th Sched T-I | Concessional local manufactured dairy/supplies |
| `ZERO_RATED` | 5th Schedule Zero-Rated (0%) | 0.0 | `PERCENTAGE` | false | STA 1990 s. 4 & 5th Sched | Zero-rated exports and specified local supplies |
| `EXEMPT` | 6th Schedule Exempt (0%) | 0.0 | `PERCENTAGE` | true | STA 1990 s. 13 & 6th Sched | Unprocessed food, basic staples (no input adjustment) |
| `FED_BEV_20` | FED Carbonated Beverages (20%) | 20.0 | `PERCENTAGE` | false | FE Act 2005 1st Schedule | Federal Excise Duty on carbonated water/beverages |
| `FED_JUICE_20` | FED Juices and Syrups (20%) | 20.0 | `PERCENTAGE` | false | FE Act 2005 1st Schedule | Federal Excise Duty on packaged fruit juices & concentrates |
| `PRA_SERVICES_16` | Punjab Sales Tax on Services (16%) | 16.0 | `PERCENTAGE` | false | PRA Act 2012 2nd Sched | Provincial services delivered within Punjab |
| `SRB_SERVICES_15` | Sindh Sales Tax on Services (15%) | 15.0 | `PERCENTAGE` | false | SRB Act 2011 2nd Sched | Provincial services delivered within Sindh |
| `KPRA_SERVICES_15` | KP Sales Tax on Services (15%) | 15.0 | `PERCENTAGE` | false | KPRA Act 2013 2nd Sched | Provincial services delivered within Khyber Pakhtunkhwa |
| `BRA_SERVICES_15` | Balochistan Sales Tax on Services (15%) | 15.0 | `PERCENTAGE` | false | BRA Act 2015 2nd Sched | Provincial services delivered within Balochistan |
| `ICT_SERVICES_16` | ICT Sales Tax on Services (16%) | 16.0 | `PERCENTAGE` | false | ICTO 2001 Schedule | Services delivered in Islamabad Capital Territory |

---

#### 31.3 Versioned Statutory Tax Rules (`tax_rules`)
`tax_rules` encapsulates the dynamic statutory taxation engine logic (Sales Tax Act 1990 s. 3(1A), 11th Schedule, and Income Tax Ordinance 2001 s. 153). Managed exclusively by `GLOBAL_ADMIN` or system migrations, never editable at individual store level.

| Code (`code`) | Name | Tax Type | Rate (%) | Basis | Unregistered Only | WHT Agent Only | Taxpayer Category | Effective From | Jurisdiction | Statutory Citation |
|:---|:---|:---|:---:|:---:|:---:|:---:|:---:|:---:|:---|:---|
| `GST_STD_18` | Standard Sales Tax (18%) | `SALES_TAX` | 18.0000 | `VALUE` | false | false | `ALL` | 2023-02-14 | `FEDERAL_FBR` | Sales Tax Act 1990 s. 3(1) |
| `FURTHER_TAX_4` | Further Tax (4%) | `FURTHER_TAX` | 4.0000 | `VALUE` | true | false | `ALL` | 2023-07-01 | `FEDERAL_FBR` | Sales Tax Act 1990 s. 3(1A) |
| `ST_WHT_11TH_SCHED` | Sales Tax Withholding (1/5th) | `SALES_TAX_WITHHOLDING` | 3.6000 | `VALUE` | false | true | `ALL` | 2020-07-01 | `FEDERAL_FBR` | 11th Schedule to STA 1990 |
| `WHT_SEC153_CO_ATL` | WHT Goods - Company Filer (5%) | `INCOME_TAX_WITHHOLDING` | 5.0000 | `VALUE` | false | true | `COMPANY` | 2024-07-01 | `FEDERAL_FBR` | ITO 2001 s. 153(1)(a) |
| `WHT_SEC153_CO_NON_ATL` | WHT Goods - Company Non-ATL (10%) | `INCOME_TAX_WITHHOLDING` | 10.0000 | `VALUE` | false | true | `COMPANY` | 2024-07-01 | `FEDERAL_FBR` | ITO 2001 s. 153 read with 10th Sched |
| `WHT_SEC153_IND_ATL` | WHT Goods - Individual Filer (5.5%) | `INCOME_TAX_WITHHOLDING` | 5.5000 | `VALUE` | false | true | `INDIVIDUAL` | 2024-07-01 | `FEDERAL_FBR` | ITO 2001 s. 153(1)(a) |
| `WHT_SEC153_IND_NON_ATL` | WHT Goods - Individual Non-ATL (11%)| `INCOME_TAX_WITHHOLDING` | 11.0000 | `VALUE` | false | true | `INDIVIDUAL` | 2024-07-01 | `FEDERAL_FBR` | ITO 2001 s. 153 read with 10th Sched |
| `WHT_SEC153_FMCG_DIST` | WHT FMCG Wholesale Concession (2%) | `INCOME_TAX_WITHHOLDING` | 2.0000 | `VALUE` | false | true | `ALL` | 2024-07-01 | `FEDERAL_FBR` | ITO 2001 2nd Sched Part II Cl 24B |

---

#### 31.4 FBR Digital Invoicing Reference Codes

##### FBR Transaction Type Codes (`saleType` on Wire)
| Code (`saleType`) | Description | Applicable Tax Category / Product Scope |
|:---|:---|:---|
| `T1000075` | Goods at standard rate (default) | Standard wholesale products taxed at 18% ad valorem under Section 3(1) |
| `T1000023` | 3rd Schedule Goods | FMCG items taxed on printed retail price (MRP) under Section 3(2)(a) |
| `T1000024` | Goods at Reduced Rate | Concessional goods under 8th Schedule Table-I |
| `T1000080` | Goods at zero-rate | Zero-rated goods under Section 4 and 5th Schedule |
| `T1000081` | Exempt goods | Exempt goods under Section 13 and 6th Schedule Table-I & II |
| `T1000021` | Goods (FED in ST Mode) | Goods subject to Federal Excise Duty collected in Sales Tax mode |
| `T1000018` | Services | Billable services under provincial revenue authority jurisdictions |

##### FBR SRO / Schedule Codes (`sroScheduleNo` on Wire)
| Code (`sroScheduleNo`) | Statutory Description | Wire Requirement |
|:---|:---|:---|
| `S1000394` | 3rd Schedule | Mandatory when `saleType` is `T1000023` |
| `S1000387` | 5th Schedule | Mandatory when `saleType` is `T1000080` |
| `S1000383` | 6th Schedule Table I | Mandatory for imported exempt goods (`T1000081`) |
| `S1000384` | 6th Schedule Table II | Mandatory for locally manufactured exempt goods (`T1000081`) |
| `S1000451` | 8th Schedule Table I | Mandatory when `saleType` is `T1000024` |
| `S1000012` | FED 1st Schedule | Mandatory when product attracts Federal Excise Duty (`T1000021`) |

##### FBR Invoice Type Codes (`invoiceType` on Wire)
| Code (`invoiceType`) | Description | POS Document Reference |
|:---:|:---|:---|
| `1` | Purchase | Incoming vendor invoice (Annexure A) |
| `2` | Sale | Outgoing sales invoice (Annexure C) |
| `3` | Debit Note | Purchase return to vendor or upward price revision |
| `4` | Credit Note | Customer sale return or downward price discount refund |

---

#### 31.5 Provinces and Revenue Authority Jurisdictions
Standardized 2-letter provincial identifier used across `stores.sellerProvinceCode`, `customers.provinceCode`, and `vendors.provinceCode`:
- `PB`: Punjab (Federal FBR for goods; Punjab Revenue Authority - PRA for services)
- `SD`: Sindh (Federal FBR for goods; Sindh Revenue Board - SRB for services)
- `KP`: Khyber Pakhtunkhwa (Federal FBR for goods; KP Revenue Authority - KPRA for services)
- `BA`: Balochistan (Federal FBR for goods; Balochistan Revenue Authority - BRA for services)
- `ICT`: Islamabad Capital Territory (Federal FBR for goods and services)
- `AJK`: Azad Jammu & Kashmir (AJK Central Board of Revenue)
- `GB`: Gilgit-Baltistan (Gilgit-Baltistan Revenue Authority)

---

#### 31.6 POS Info Singleton Baseline (`pos_info`)
A single global row provisioned at deployment, readable by all authenticated devices and synchronized locally for offline FBR payload generation:
- `id`: `gen_random_uuid()`
- `software_name`: `Sasta POS`
- `software_version`: `1.0.0`
- `pos_name`: `Sasta POS Wholesale Edition`
- `vendor_name`: `Sasta POS (Pvt.) Ltd`
- `vendor_ntn`: `7654321-0`
- `registration_number`: `PRAL-SP-2026-001`
- `is_active`: `true`

---

#### 31.7 Development & Testing Seed Profiles

##### Default Wholesale Store (`stores`)
- `name`: `Al-Madina Wholesale Cash & Carry`
- `strn`: `1234567-8`
- `ntn`: `1234567-1`
- `salesTaxRegistrationStatus`: `REGISTERED`
- `taxpayerCategory`: `COMPANY`
- `sellerProvinceCode`: `PB`
- `isWithholdingAgent`: `true`

##### Representative Customer Personas (`customers`)
| Code | Name | STRN | NTN / CNIC | Status | Buyer Type | ATL | WHT Agent | Province | Tax Calculation Profile |
|:---|:---|:---|:---|:---:|:---:|:---:|:---:|:---:|:---|
| `CUST-CORP-01` | Metro Cash & Carry Ltd | `3277876123456` | NTN `9876543-2` | `REGISTERED` | `COMPANY` | `ACTIVE` | true | `PB` | Standard 18% GST; WHT withheld; No Further Tax |
| `CUST-IND-01` | Bismillah Karyana Store (Akram Khan) | `3277876654321` | NTN `2345678-9` | `REGISTERED` | `INDIVIDUAL` | `ACTIVE` | false | `PB` | Standard 18% GST; No Further Tax; No WHT |
| `CUST-UNREG-BIZ` | Madina Traders (Tariq Mehmood) | *None* | CNIC `35202-1234567-1` | `UNREGISTERED` | `INDIVIDUAL` | `ACTIVE` | false | `PB` | Standard 18% GST + **4% Further Tax** (s. 3(1A)) |
| `CUST-WALKIN` | Cash Walk-in Customer | *None* | *None* | `UNREGISTERED` | `INDIVIDUAL` | `INACTIVE` | false | `PB` | End consumer: 18% GST; Exempt from Further Tax if retail <50k |
| `CUST-NON-ATL` | Ghazi General Store | *None* | CNIC `35201-9876543-3` | `UNREGISTERED` | `INDIVIDUAL` | `INACTIVE` | false | `PB` | 18% GST + **4% Further Tax**; 100% WHT penalty |
| `CUST-WHT-GOVT` | District Health Authority Lahore | `3277876000001` | NTN `0000001-9` | `REGISTERED` | `WITHHOLDING_AGENT` | `ACTIVE` | true | `PB` | 18% GST; Withholds 1/5th Sales Tax (11th Sched) & Sec 153 WHT |

##### Representative Vendor Personas (`vendors`)
| Code | Name | STRN | NTN | Status | Vendor Type | ATL | Province | Tax Accounting Profile |
|:---|:---|:---|:---|:---:|:---:|:---:|:---:|:---|
| `VEND-UNILEVER` | Unilever Pakistan Ltd | `0101980500191` | `0801234-5` | `REGISTERED` | `MANUFACTURER` | `ACTIVE` | `SD` | Standard input tax credit fully admissible under Sec 7/8 |
| `VEND-GRAIN` | Punjab Rice Mills & Wholesalers | `0302870400282` | `1122334-4` | `REGISTERED` | `WHOLESALER` | `ACTIVE` | `PB` | Zero-rated / exempt supplies (Annexure A reconciliation) |
| `VEND-FARMER` | Chaudhry Farm Supplies | *None* | CNIC `35301-4433221-1` | `UNREGISTERED` | `AGRICULTURAL_PRODUCER` | `ACTIVE` | `PB` | Unregistered: 0% input tax; inadmissible under Section 8 |

##### Product Catalogue Seed Matrix (`02_products.sql`)
The 50 seed products are mapped across the statutory taxation regimes:
1. **Third Schedule MRP Items (`taxBasis = 'MARGINAL_MRP'`, `taxClassification = 'THIRD_SCHEDULE'`)**:
   - Soaps (`HOM-002`, `HOM-003`), Toothpaste (`HOM-005`), Shampoo (`HOM-004`), Detergent (`HOM-001`), Tea Retail Packs (`TEA-001`, `TEA-002`, `TEA-003`), Biscuits (`SNK-003`, `SNK-004`), Chocolates (`SNK-005`).
   - Sales tax is calculated on `retailPrice * quantity`, regardless of the discounted wholesale `unitPrice`. Further Tax does NOT apply to Third Schedule items.
2. **Standard Ad Valorem Items (`taxBasis = 'AD_VALOREM'`, `taxClassification = 'STANDARD_RATED'`)**:
   - Packaged salt (`GRC-007`), bottled drinking water (`BEV-003`), snacks (`SNK-001`, `SNK-002`).
   - Tax calculated on wholesale price. Subject to 4% Further Tax if buyer has no STRN.
3. **Federal Excise Duty Items (`fedApplicable = true`, `fedRate = 20.00`)**:
   - Carbonated drinks (`BEV-001` Pepsi 1.5L, `BEV-002` Coca-Cola Can), Fruit Juices (`BEV-004` Shezan Mango 1L).
   - Subject to 20% FED + 18% Sales Tax on base price + FED.
4. **Zero-Rated / Exempt Staples (`isExempt = true` or `ZERO_RATED`)**:
   - Sugar loose (`GRC-001`), Basmati Rice (`GRC-002`), Atta Flour (`GRC-003`), Pulses (`GRC-005`, `GRC-006`), Farm Eggs (`DRY-005`).
   - 0% sales tax, 0% further tax.

---

#### 31.8 PowerSync Offline Sync Rules for Seed & Reference Data
To guarantee that desktop and mobile terminals can perform legal, deterministic tax calculations and offline FBR invoice preparation without server connectivity, the following reference tables are synchronized to all authenticated store devices:
- `units_of_measures`: All rows (`SELECT * FROM units_of_measures`).
- `pos_info`: Singleton row (`SELECT * FROM pos_info`).
- `tax_categories`: All global rows (`store_id IS NULL`) plus store custom overrides (`SELECT * FROM tax_categories WHERE store_id IS NULL OR store_id = auth.parameter('store_id')`).
- `tax_rules`: All global statutory rules (`SELECT * FROM tax_rules WHERE effective_to IS NULL OR effective_to >= CURRENT_DATE`).
- `products` & `product_tax_categories`: Store scoped with tax basis, retail price, and UoM references.
- `customers` & `vendors`: Store scoped with registration status, STRN, NTN, CNIC, ATL status, and WHT agent flags.

Reference data in local SQLite is read-only for cashiers; changes to statutory tax rules, FBR UoM codes, or tax categories are authoritatively authored on the server by `GLOBAL_ADMIN` and broadcast seamlessly via PowerSync replication streams.