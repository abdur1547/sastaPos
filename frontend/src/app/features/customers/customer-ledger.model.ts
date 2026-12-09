import {
  DatePreset,
  DEFAULT_LEDGER_PAGE_SIZE,
  DEFAULT_LEDGER_SORT,
  LEDGER_DATE_PRESET_LABELS,
  LEDGER_PAGE_SIZE_OPTIONS,
  LEDGER_TYPE_LABELS,
  LedgerDatePreset,
  LedgerDateRange,
  LedgerDirection,
  LedgerEntryType,
  LedgerPageRequest,
  LedgerSort,
  LedgerSortDirection,
  LedgerSortField,
  LedgerStatusFilter,
  ledgerTypeLabel,
} from "../../shared/models/ledger.model";

export {
  type DatePreset,
  DEFAULT_LEDGER_PAGE_SIZE,
  DEFAULT_LEDGER_SORT,
  LEDGER_DATE_PRESET_LABELS,
  LEDGER_PAGE_SIZE_OPTIONS,
  LEDGER_TYPE_LABELS,
  type LedgerDatePreset,
  type LedgerDateRange,
  type LedgerDirection,
  type LedgerEntryType,
  type LedgerPageRequest,
  type LedgerSort,
  type LedgerSortDirection,
  type LedgerSortField,
  type LedgerStatusFilter,
  ledgerTypeLabel,
};

/** Types a customer account can carry; purchase types belong to vendor ledgers. */
export const CUSTOMER_LEDGER_TYPES: readonly LedgerEntryType[] = [
  "SALE",
  "PAYMENT",
  "SALE_RETURN",
  "ADJUSTMENT",
];

export interface CustomerLedgerFilters {
  /** Reference number, description or amount. */
  readonly search: string;
  readonly datePreset: LedgerDatePreset;
  /** Inclusive local calendar dates (`YYYY-MM-DD`), used when `datePreset` is `custom`. */
  readonly customFrom: string;
  readonly customTo: string;
  readonly type: LedgerEntryType | "ALL";
  readonly direction: LedgerDirection | "ALL";
  readonly status: LedgerStatusFilter;
}

export const DEFAULT_LEDGER_FILTERS: CustomerLedgerFilters = {
  search: "",
  datePreset: "all",
  customFrom: "",
  customTo: "",
  type: "ALL",
  direction: "ALL",
  status: "ALL",
};

export interface CustomerLedgerEntry {
  readonly id: string;
  readonly occurredAt: Date;
  readonly direction: LedgerDirection;
  /** Kept as text so legacy or future types still render instead of failing the page. */
  readonly type: string;
  readonly amount: string;
  readonly referenceNumber: string | null;
  readonly description: string | null;
  readonly voided: boolean;
  readonly voidReason: string | null;
  readonly saleId: string | null;
  /**
   * Account balance right after this entry, over the customer's full history in posting order.
   * Voided originals stay in the sum because their reversing entries restore the balance.
   */
  readonly balanceAfter: string;
}

export interface CustomerLedgerPage {
  readonly items: readonly CustomerLedgerEntry[];
  readonly total: number;
  /** Totals across every entry matching the filters, not just the visible page. */
  readonly totalDebit: string;
  readonly totalCredit: string;
}

export const EMPTY_LEDGER_PAGE: CustomerLedgerPage = {
  items: [],
  total: 0,
  totalDebit: "0.00",
  totalCredit: "0.00",
};
