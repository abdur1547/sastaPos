export type SalesReportDatePreset =
  | "today"
  | "yesterday"
  | "thisWeek"
  | "thisMonth"
  | "custom";

export interface SalesReportFilters {
  readonly datePreset: SalesReportDatePreset;
  readonly customFrom: string;
  readonly customTo: string;
  readonly cashierId: string;
  readonly customerId: string;
  readonly saleType: "ALL" | "DEBIT" | "CREDIT";
  readonly paymentMethod: "ALL" | "CASH" | "BANK";
  readonly status: "ALL" | "COMPLETED" | "VOIDED";
  readonly search: string;
}

export const DEFAULT_SALES_REPORT_FILTERS: SalesReportFilters = {
  datePreset: "today",
  customFrom: "",
  customTo: "",
  cashierId: "",
  customerId: "",
  saleType: "ALL",
  paymentMethod: "ALL",
  status: "ALL",
  search: "",
};

export interface SalesReportSummary {
  readonly totalSales: string;
  readonly cashCollected: string;
  readonly creditAdded: string;
  readonly discountsGiven: string;
  readonly taxCollected: string;
  readonly salesCount: number;
}

export const EMPTY_SALES_REPORT_SUMMARY: SalesReportSummary = {
  totalSales: "0.00",
  cashCollected: "0.00",
  creditAdded: "0.00",
  discountsGiven: "0.00",
  taxCollected: "0.00",
  salesCount: 0,
};

export interface SalesReportLineItem {
  readonly id: string;
  readonly pctCode: string;
  readonly productName: string;
  readonly quantity: string;
  readonly unitPrice: string;
  readonly discountAmount: string;
  readonly taxRate: string;
  readonly lineTotal: string;
}

export interface SalesReportSaleItem {
  readonly index: number;
  readonly id: string;
  readonly invoiceNumber: string;
  readonly soldAt: Date;
  readonly status: "COMPLETED" | "VOIDED";
  readonly customerName: string;
  readonly cashierName: string;
  readonly amount: string;
  readonly paid: string;
  readonly remaining: string;
  readonly saleType: "DEBIT" | "CREDIT";
  readonly fbrStatus?: "PENDING_UPLOAD" | "NEEDS_ATTENTION" | "FISCAL_ACCEPTED" | null;
  readonly fbrInvoiceId?: string | null;
  readonly items: readonly SalesReportLineItem[];
}

export interface SalesReportRefund {
  readonly id: string;
  readonly originalInvoiceNumber: string;
  readonly eventDate: Date;
  readonly customerName: string;
  readonly reason: string;
  readonly amount: string;
  readonly type: string;
}

export interface CashierOption {
  readonly id: string;
  readonly name: string;
}

export interface SalesReportData {
  readonly summary: SalesReportSummary;
  readonly sales: readonly SalesReportSaleItem[];
  readonly refunds: readonly SalesReportRefund[];
}

export const EMPTY_SALES_REPORT_DATA: SalesReportData = {
  summary: EMPTY_SALES_REPORT_SUMMARY,
  sales: [],
  refunds: [],
};
