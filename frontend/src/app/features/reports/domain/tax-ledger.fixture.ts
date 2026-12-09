import { TaxLedgerRecord } from "../../../core/powersync/app-schema";

const EMPTY_TAX_LEDGER: Omit<TaxLedgerRecord, "id"> = {
  store_id: null,
  tax_period: null,
  transaction_type: null,
  direction: null,
  document_id: null,
  document_item_id: null,
  invoice_number: null,
  party_type: null,
  party_id: null,
  party_name: null,
  party_ntn: null,
  party_strn: null,
  party_cnic: null,
  party_registration_status: null,
  tax_type: null,
  tax_rate: null,
  taxable_base: null,
  tax_amount: null,
  is_recoverable: null,
  is_inadmissible: null,
  inadmissible_reason: null,
  reversal_of_tax_entry_id: null,
  pct_code: null,
  party_province: null,
  buyer_type: null,
  sale_type: null,
  occurred_at: null,
  date_created: null,
  last_updated: null,
};

/** Test fixture: a tax_ledgers row with every column not given left null, as SQLite returns it. */
export function taxLedgerRecord(
  fields: Partial<TaxLedgerRecord> & Pick<TaxLedgerRecord, "id">,
): TaxLedgerRecord {
  return { ...EMPTY_TAX_LEDGER, ...fields };
}
