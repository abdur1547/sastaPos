export type DatePreset =
  | "today"
  | "yesterday"
  | "last7"
  | "thisMonth"
  | "lastMonth"
  | "all"
  | "custom";

export type LedgerDirection = "DEBIT" | "CREDIT";
export type LedgerEntryType =
  | "SALE"
  | "PAYMENT"
  | "SALE_RETURN"
  | "ADJUSTMENT"
  | "PURCHASE"
  | "PURCHASE_RETURN";
export type LedgerStatusFilter = "ALL" | "ACTIVE" | "VOIDED";
export type LedgerSortDirection = "asc" | "desc";
export type LedgerDatePreset = DatePreset;

export const LEDGER_TYPE_LABELS: Record<LedgerEntryType, string> = {
  SALE: "Sale",
  PAYMENT: "Payment",
  SALE_RETURN: "Sale return",
  ADJUSTMENT: "Adjustment",
  PURCHASE: "Purchase",
  PURCHASE_RETURN: "Purchase return",
};

export const LEDGER_DATE_PRESET_LABELS: Record<LedgerDatePreset, string> = {
  all: "All time",
  today: "Today",
  yesterday: "Yesterday",
  last7: "Last 7 days",
  thisMonth: "This month",
  lastMonth: "Last month",
  custom: "Custom range",
};

export type LedgerSortField =
  | "occurredAt"
  | "type"
  | "referenceNumber"
  | "description"
  | "debit"
  | "credit"
  | "balance";

export interface LedgerSort {
  readonly field: LedgerSortField;
  readonly direction: LedgerSortDirection;
}

export const DEFAULT_LEDGER_SORT: LedgerSort = {
  field: "occurredAt",
  direction: "desc",
};

export const DEFAULT_LEDGER_PAGE_SIZE = 25;
export const LEDGER_PAGE_SIZE_OPTIONS = [10, 25, 50, 100] as const;

export interface LedgerPageRequest {
  readonly pageIndex: number;
  readonly pageSize: number;
}

/** Resolved UTC `[from, to)` bounds in SQLite `datetime()` format; null means unbounded. */
export interface LedgerDateRange {
  readonly from: string | null;
  readonly to: string | null;
}

export function ledgerTypeLabel(type: string): string {
  return (
    LEDGER_TYPE_LABELS[type as LedgerEntryType] ??
    type.replace(/_/g, " ").toLowerCase()
  );
}

