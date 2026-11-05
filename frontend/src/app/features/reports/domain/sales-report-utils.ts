import {
  SalesReportData,
  SalesReportDatePreset,
  SalesReportFilters,
} from "../models/sales-report.model";

export interface ResolvedDateRange {
  readonly fromSql: string | null;
  readonly toSql: string | null;
  readonly fromDateStr: string;
  readonly toDateStr: string;
}

export function toSqliteUtc(date: Date): string {
  return date.toISOString().slice(0, 19).replace("T", " ");
}

export function toIsoDateOnly(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  const d = String(date.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

export function parseLocalDate(value: string): Date | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value.trim());
  if (!match) {
    return null;
  }
  const date = new Date(
    Number(match[1]),
    Number(match[2]) - 1,
    Number(match[3]),
  );
  return date.getMonth() === Number(match[2]) - 1 ? date : null;
}

function startOfLocalDay(date: Date): Date {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate());
}

function addDays(date: Date, days: number): Date {
  const next = new Date(date);
  next.setDate(next.getDate() + days);
  return next;
}

function startOfLocalWeek(date: Date): Date {
  const d = startOfLocalDay(date);
  const day = d.getDay();
  // Monday as start of week: day 0 is Sunday, so diff = -6, otherwise 1 - day
  const diff = day === 0 ? -6 : 1 - day;
  return addDays(d, diff);
}

export function resolveReportDateRange(
  preset: SalesReportDatePreset,
  customFrom: string,
  customTo: string,
  now: Date = new Date(),
): ResolvedDateRange {
  const today = startOfLocalDay(now);

  switch (preset) {
    case "today": {
      const tomorrow = addDays(today, 1);
      return {
        fromSql: toSqliteUtc(today),
        toSql: toSqliteUtc(tomorrow),
        fromDateStr: toIsoDateOnly(today),
        toDateStr: toIsoDateOnly(today),
      };
    }
    case "yesterday": {
      const yesterday = addDays(today, -1);
      return {
        fromSql: toSqliteUtc(yesterday),
        toSql: toSqliteUtc(today),
        fromDateStr: toIsoDateOnly(yesterday),
        toDateStr: toIsoDateOnly(yesterday),
      };
    }
    case "thisWeek": {
      const weekStart = startOfLocalWeek(today);
      const weekEnd = addDays(weekStart, 7);
      return {
        fromSql: toSqliteUtc(weekStart),
        toSql: toSqliteUtc(weekEnd),
        fromDateStr: toIsoDateOnly(weekStart),
        toDateStr: toIsoDateOnly(addDays(weekEnd, -1)),
      };
    }
    case "thisMonth": {
      const monthStart = new Date(today.getFullYear(), today.getMonth(), 1);
      const nextMonthStart = new Date(
        today.getFullYear(),
        today.getMonth() + 1,
        1,
      );
      return {
        fromSql: toSqliteUtc(monthStart),
        toSql: toSqliteUtc(nextMonthStart),
        fromDateStr: toIsoDateOnly(monthStart),
        toDateStr: toIsoDateOnly(addDays(nextMonthStart, -1)),
      };
    }
    case "custom": {
      let from = parseLocalDate(customFrom);
      let to = parseLocalDate(customTo);
      if (from && to && from > to) {
        [from, to] = [to, from];
      }
      return {
        fromSql: from ? toSqliteUtc(from) : null,
        toSql: to ? toSqliteUtc(addDays(to, 1)) : null,
        fromDateStr: from ? toIsoDateOnly(from) : "",
        toDateStr: to ? toIsoDateOnly(to) : "",
      };
    }
    default: {
      return {
        fromSql: null,
        toSql: null,
        fromDateStr: "",
        toDateStr: "",
      };
    }
  }
}

export function buildClientSalesReportCsv(
  data: SalesReportData,
  filters: SalesReportFilters,
  storeName: string,
): string {
  const lines: string[] = [];

  const esc = (s: string | null | undefined): string =>
    `"${(s ?? "").replace(/"/g, '""')}"`;

  const formatTax = (rateStr: string | null | undefined): string => {
    if (!rateStr) return "0%";
    const num = Number(rateStr);
    if (isNaN(num) || num === 0) return "0%";
    const pct = num <= 1 ? num * 100 : num;
    return `${pct}%`;
  };

  // 1. Store & Document Header (comma-separated key-value pairs matching PDF header)
  lines.push([esc("Store Name"), esc(storeName)].join(","));
  lines.push([esc("Report Title"), esc("Sales Report & Register")].join(","));
  lines.push([esc("Period Preset"), esc(filters.datePreset)].join(","));
  if (filters.customFrom || filters.customTo) {
    lines.push([esc("Period"), esc(`${filters.customFrom} to ${filters.customTo}`)].join(","));
  }
  lines.push([esc("Generated At"), esc(new Date().toISOString().slice(0, 19).replace("T", " "))].join(","));
  lines.push("");

  // 2. Executive Financial Summary (matching PDF summary cards)
  lines.push(esc("--- EXECUTIVE FINANCIAL SUMMARY ---"));
  lines.push([esc("Metric"), esc("Amount (Rs)"), esc("Notes / Details")].join(","));
  lines.push([esc("Total Sales Amount"), esc(data.summary.totalSales), esc(`${data.summary.salesCount} completed sales`)].join(","));
  lines.push([esc("Cash Collected"), esc(data.summary.cashCollected), esc("Physical cash in drawer")].join(","));
  lines.push([esc("Credit Added"), esc(data.summary.creditAdded), esc("Customer balance receivables")].join(","));
  lines.push([esc("Discounts Given"), esc(data.summary.discountsGiven), esc("Trade discounts allowed")].join(","));
  lines.push([esc("Tax Collected"), esc(data.summary.taxCollected), esc("Sales tax & further tax")].join(","));
  lines.push("");

  // 3. Sales Register & Line-Item Breakdown Table
  lines.push(esc("--- SALES REGISTER & LINE-ITEM BREAKDOWN ---"));
  lines.push(
    [
      esc("#"),
      esc("Invoice Number"),
      esc("Date & Time"),
      esc("Customer"),
      esc("Cashier"),
      esc("Sale Type"),
      esc("Product Name"),
      esc("PCT Code"),
      esc("Quantity"),
      esc("Unit Price (Rs)"),
      esc("Discount (Rs)"),
      esc("Tax Rate"),
      esc("Line Total (Rs)"),
      esc("Invoice Total (Rs)"),
      esc("Paid (Rs)"),
      esc("Remaining (Rs)"),
    ].join(","),
  );

  for (const sale of data.sales) {
    const soldAtStr = sale.soldAt.toISOString().slice(0, 19).replace("T", " ");
    const custStr = sale.customerName || "Walk-in Customer";
    const cashierStr = sale.cashierName || "—";
    const saleTypeStr = sale.saleType || "DEBIT";

    if (sale.items.length === 0) {
      lines.push(
        [
          esc(String(sale.index)),
          esc(sale.invoiceNumber),
          esc(soldAtStr),
          esc(custStr),
          esc(cashierStr),
          esc(saleTypeStr),
          esc("No line items"),
          esc("—"),
          esc("0"),
          esc("0.00"),
          esc("0.00"),
          esc("0%"),
          esc("0.00"),
          esc(sale.amount),
          esc(sale.paid),
          esc(sale.remaining),
        ].join(","),
      );
    } else {
      let first = true;
      for (const item of sale.items) {
        lines.push(
          [
            esc(first ? String(sale.index) : ""),
            esc(sale.invoiceNumber),
            esc(soldAtStr),
            esc(custStr),
            esc(cashierStr),
            esc(saleTypeStr),
            esc(item.productName),
            esc(item.pctCode || "—"),
            esc(item.quantity),
            esc(item.unitPrice),
            esc(item.discountAmount),
            esc(formatTax(item.taxRate)),
            esc(item.lineTotal),
            esc(first ? sale.amount : ""),
            esc(first ? sale.paid : ""),
            esc(first ? sale.remaining : ""),
          ].join(","),
        );
        first = false;
      }
    }
  }

  // 4. Returns & Refunds Table
  if (data.refunds.length > 0) {
    lines.push("");
    lines.push(esc("--- RETURNS & REFUNDS ---"));
    lines.push(
      [
        esc("Original Invoice"),
        esc("Date & Time"),
        esc("Customer"),
        esc("Reason"),
        esc("Refund Amount (Rs)"),
        esc("Type"),
      ].join(","),
    );
    for (const ref of data.refunds) {
      lines.push(
        [
          esc(ref.originalInvoiceNumber),
          esc(ref.eventDate.toISOString().slice(0, 19).replace("T", " ")),
          esc(ref.customerName || "Walk-in Customer"),
          esc(ref.reason),
          esc(ref.amount),
          esc(ref.type),
        ].join(","),
      );
    }
  }

  // 5. Grand Totals (matching PDF Section 6)
  lines.push("");
  lines.push(esc("--- GRAND TOTALS ---"));
  lines.push([esc("Total Sales Count"), esc(String(data.summary.salesCount))].join(","));
  lines.push([esc("Total Sales Amount (Rs)"), esc(data.summary.totalSales)].join(","));
  lines.push([esc("Cash Collected (Rs)"), esc(data.summary.cashCollected)].join(","));
  lines.push([esc("Credit Added (Rs)"), esc(data.summary.creditAdded)].join(","));
  lines.push([esc("Discounts Given (Rs)"), esc(data.summary.discountsGiven)].join(","));
  lines.push([esc("Tax Collected (Rs)"), esc(data.summary.taxCollected)].join(","));

  return "\uFEFF" + lines.join("\r\n");
}

export function downloadBlob(blob: Blob, filename: string): void {
  const url = window.URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  window.URL.revokeObjectURL(url);
}

export function downloadCsv(csvContent: string, filename: string): void {
  const blob = new Blob([csvContent], { type: "text/csv;charset=utf-8;" });
  downloadBlob(blob, filename);
}

