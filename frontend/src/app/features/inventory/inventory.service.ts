import { Injectable, inject } from "@angular/core";
import { Observable, combineLatest, map, of } from "rxjs";

import { AuthService } from "../../core/auth/auth.service";
import { FileExportService } from "../../core/export/file-export.service";
import { StoreRepository } from "../store/store.repository";
import { toSqliteUtc } from "./data/inventory-row.mapper";
import {
  InventoryQuery,
  InventoryRepository,
  StockAdjustmentAuditQuery,
} from "./data/inventory.repository";
import {
  DatePreset,
  EMPTY_INVENTORY_SUMMARY,
  EMPTY_STOCK_ADJUSTMENT_SUMMARY,
  InventoryFilters,
  InventoryPage,
  InventoryPageRequest,
  InventorySort,
  InventorySummary,
  NewStockAdjustment,
  OccurredAtRange,
  ProductOption,
  StockAdjustmentAuditItem,
  StockAdjustmentAuditSummary,
  StockAdjustmentFilters,
  StockMovementItem,
  UnitOfMeasureOption,
} from "./models/inventory.model";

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

export interface InventoryDateRangeInfo {
  readonly fromSql: string | null;
  readonly toSql: string | null;
  readonly fromDateStr: string;
  readonly toDateStr: string;
}

export function resolveOccurredAtRange(
  preset: DatePreset,
  customFrom: string,
  customTo: string,
  now: Date = new Date(),
): OccurredAtRange {
  const startOfToday = new Date(
    now.getFullYear(),
    now.getMonth(),
    now.getDate(),
  );

  switch (preset) {
    case "today": {
      const tomorrow = new Date(startOfToday);
      tomorrow.setDate(tomorrow.getDate() + 1);
      return { from: toSqliteUtc(startOfToday), to: toSqliteUtc(tomorrow) };
    }
    case "yesterday": {
      const yesterday = new Date(startOfToday);
      yesterday.setDate(yesterday.getDate() - 1);
      return { from: toSqliteUtc(yesterday), to: toSqliteUtc(startOfToday) };
    }
    case "last7": {
      const sevenDaysAgo = new Date(startOfToday);
      sevenDaysAgo.setDate(sevenDaysAgo.getDate() - 6);
      const tomorrow = new Date(startOfToday);
      tomorrow.setDate(tomorrow.getDate() + 1);
      return { from: toSqliteUtc(sevenDaysAgo), to: toSqliteUtc(tomorrow) };
    }
    case "thisMonth": {
      const firstOfMonth = new Date(now.getFullYear(), now.getMonth(), 1);
      const firstOfNextMonth = new Date(
        now.getFullYear(),
        now.getMonth() + 1,
        1,
      );
      return {
        from: toSqliteUtc(firstOfMonth),
        to: toSqliteUtc(firstOfNextMonth),
      };
    }
    case "lastMonth": {
      const firstOfLastMonth = new Date(
        now.getFullYear(),
        now.getMonth() - 1,
        1,
      );
      const firstOfThisMonth = new Date(now.getFullYear(), now.getMonth(), 1);
      return {
        from: toSqliteUtc(firstOfLastMonth),
        to: toSqliteUtc(firstOfThisMonth),
      };
    }
    case "custom": {
      let from: Date | null = customFrom ? parseLocalDate(customFrom) : null;
      let to: Date | null = customTo ? parseLocalDate(customTo) : null;
      if (from && to && from > to) {
        [from, to] = [to, from];
      }
      return {
        from: from ? toSqliteUtc(from) : null,
        to: to
          ? toSqliteUtc(
              new Date(to.getFullYear(), to.getMonth(), to.getDate() + 1),
            )
          : null,
      };
    }
    case "all":
    default:
      return { from: null, to: null };
  }
}

export function resolveInventoryReportDates(
  preset: DatePreset,
  customFrom: string,
  customTo: string,
  now: Date = new Date(),
): { fromDateStr: string; toDateStr: string } {
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());

  switch (preset) {
    case "today":
      return {
        fromDateStr: toIsoDateOnly(today),
        toDateStr: toIsoDateOnly(today),
      };
    case "yesterday": {
      const y = new Date(today);
      y.setDate(y.getDate() - 1);
      return { fromDateStr: toIsoDateOnly(y), toDateStr: toIsoDateOnly(y) };
    }
    case "last7": {
      const s = new Date(today);
      s.setDate(s.getDate() - 6);
      return { fromDateStr: toIsoDateOnly(s), toDateStr: toIsoDateOnly(today) };
    }
    case "thisMonth": {
      const mStart = new Date(today.getFullYear(), today.getMonth(), 1);
      return {
        fromDateStr: toIsoDateOnly(mStart),
        toDateStr: toIsoDateOnly(today),
      };
    }
    case "lastMonth": {
      const lmStart = new Date(today.getFullYear(), today.getMonth() - 1, 1);
      const lmEnd = new Date(today.getFullYear(), today.getMonth(), 0);
      return {
        fromDateStr: toIsoDateOnly(lmStart),
        toDateStr: toIsoDateOnly(lmEnd),
      };
    }
    case "custom": {
      let from = customFrom ? parseLocalDate(customFrom) : null;
      let to = customTo ? parseLocalDate(customTo) : null;
      if (from && to && from > to) {
        [from, to] = [to, from];
      }
      return {
        fromDateStr: from ? toIsoDateOnly(from) : "2000-01-01",
        toDateStr: to ? toIsoDateOnly(to) : toIsoDateOnly(today),
      };
    }
    case "all":
    default:
      return {
        fromDateStr: "2000-01-01",
        toDateStr: toIsoDateOnly(new Date(today.getFullYear() + 1, 11, 31)),
      };
  }
}

export function buildClientInventoryReportCsv(
  items: readonly StockMovementItem[],
  summary: InventorySummary,
  storeName: string,
  storeNtn: string,
  filters?: InventoryFilters,
): string {
  const rows: string[] = [];

  rows.push(`"Store:","${storeName}"`);
  rows.push(`"NTN:","${storeNtn}"`);
  rows.push(`"Report:","Inventory Movement & Valuation Report (Stock Ledger)"`);
  rows.push(`"Generated:","${new Date().toLocaleString()}"`);
  if (filters) {
    rows.push(
      `"Filter Preset:","${filters.datePreset}","Direction:","${filters.direction}","Type:","${filters.type}","Reason:","${filters.reason}"`,
    );
  }
  rows.push("");

  // Summary Metrics Section
  rows.push(`"--- SUMMARY TOTALS ---"`);
  rows.push(`"Total Movements:","${summary.movementCount}"`);
  rows.push(`"Net Inventory Value Change:","Rs ${summary.netInventoryValue}"`);
  rows.push(`"Value Added (In):","Rs ${summary.inventoryValueIn}"`);
  rows.push(`"Value Consumed (Out):","Rs ${summary.inventoryValueOut}"`);
  rows.push(
    `"Unknown Cost Movements Count:","${summary.unknownCostCount}${summary.unknownCostCount > 0 ? " (WARNING: Unvalued stock transactions present)" : ""}"`,
  );
  rows.push("");

  // Quantities grouped by unit
  rows.push(`"--- QUANTITIES BY UNIT OF MEASURE (NOT SUMMED ACROSS UNITS) ---"`);
  rows.push(`"Unit Name","Unit Code","Qty In","Qty Out","Net Quantity"`);
  for (const u of summary.quantitiesByUnit) {
    rows.push(
      `"${u.unitName}","${u.unitCode}","+${u.quantityIn}","-${u.quantityOut}","${u.netQuantity}"`,
    );
  }
  rows.push("");

  // Detail Ledger Table
  rows.push(`"--- STOCK MOVEMENT JOURNAL ENTRIES ---"`);
  rows.push(
    [
      "Posting Time",
      "Product Name",
      "SKU",
      "Barcode",
      "Unit",
      "Movement Type",
      "Direction",
      "Qty In",
      "Qty Out",
      "Stock Before",
      "Stock After",
      "Moving Unit Cost (6 dec)",
      "Signed Value Change",
      "Inventory Value After",
      "Source Document #",
      "Party",
      "Actor / Staff",
      "Reason / Description",
      "Reversal",
    ]
      .map((h) => `"${h}"`)
      .join(","),
  );

  for (const item of items) {
    const unitCostFormatted =
      item.costStatus === "UNKNOWN"
        ? "UNKNOWN"
        : item.unitCost != null
          ? Number(item.unitCost).toFixed(6)
          : "";

    rows.push(
      [
        item.occurredAt.toLocaleString(),
        item.productName,
        item.productSku ?? "",
        item.productBarcode ?? "",
        item.unitCode,
        item.movementLabel,
        item.direction,
        item.quantityIn ?? "",
        item.quantityOut ?? "",
        item.quantityBefore,
        item.quantityAfter,
        unitCostFormatted,
        item.valueChange ?? "",
        item.inventoryValueAfter ?? "",
        item.sourceInvoiceNumber ?? item.sourceType,
        item.partyName ?? "",
        item.staffName ?? "",
        item.description,
        item.isReversal ? "YES" : "NO",
      ]
        .map((v) => `"${String(v).replace(/"/g, '""')}"`)
        .join(","),
    );
  }

  return "\uFEFF" + rows.join("\r\n");
}

export function buildClientAuditReportCsv(
  items: readonly StockAdjustmentAuditItem[],
  summary: StockAdjustmentAuditSummary,
  storeName: string,
  storeNtn: string,
): string {
  const rows: string[] = [];

  rows.push(`"Store:","${storeName}"`);
  rows.push(`"NTN:","${storeNtn}"`);
  rows.push(`"Report:","Stocktake & Cost Adjustment Audit Report"`);
  rows.push(`"Generated:","${new Date().toLocaleString()}"`);
  rows.push("");

  rows.push(`"--- AUDIT SUMMARY ---"`);
  rows.push(`"Total Manual Adjustments:","${summary.totalCount}"`);
  rows.push(`"Total Write-offs (Damage/Loss/Shrinkage):","Rs ${summary.totalWriteOffAmount}"`);
  rows.push(`"Write-off Transactions Count:","${summary.writeOffCount}"`);
  rows.push(`"Total Additions (Opening/Surplus):","Rs ${summary.totalAdditionAmount}"`);
  rows.push(`"Net Valuation Adjustment:","Rs ${summary.netAdjustedAmount}"`);
  rows.push("");

  rows.push(`"--- QUANTITIES ADJUSTED BY UNIT ---"`);
  rows.push(`"Unit Code","Additions In","Reductions Out","Net Qty Adjusted"`);
  for (const u of summary.quantitiesByUnit) {
    rows.push(
      `"${u.unitCode}","+${u.quantityIn}","-${u.quantityOut}","${u.netQuantity}"`,
    );
  }
  rows.push("");

  rows.push(`"--- ADJUSTMENT AUDIT RECORDS ---"`);
  rows.push(
    [
      "Posting Time",
      "Product Name",
      "SKU",
      "Barcode",
      "Unit",
      "Adjustment Type",
      "Reason",
      "Qty Adjusted",
      "Stock Before",
      "Stock After",
      "Carrying Unit Cost",
      "Value Impact",
      "Write-off Amount",
      "Reason Notes / Description",
      "Actor / Staff",
    ]
      .map((h) => `"${h}"`)
      .join(","),
  );

  for (const item of items) {
    rows.push(
      [
        item.occurredAt.toLocaleString(),
        item.productName,
        item.productSku ?? "",
        item.productBarcode ?? "",
        item.unitCode,
        item.type,
        item.reasonLabel,
        item.type === "ADJUSTMENT_OUT" ? `-${item.quantity}` : `+${item.quantity}`,
        item.quantityBefore,
        item.quantityAfter,
        item.unitCost ? Number(item.unitCost).toFixed(6) : "UNKNOWN",
        item.valueChange ?? "",
        item.isWriteOff ? item.writeOffAmount : "0.00",
        item.description,
        item.staffName ?? "",
      ]
        .map((v) => `"${String(v).replace(/"/g, '""')}"`)
        .join(","),
    );
  }

  return "\uFEFF" + rows.join("\r\n");
}

@Injectable({ providedIn: "root" })
export class InventoryService {
  private readonly repository = inject(InventoryRepository);
  private readonly auth = inject(AuthService);
  private readonly stores = inject(StoreRepository);
  private readonly fileExport = inject(FileExportService);

  watchPage(
    filters: InventoryFilters,
    sort: InventorySort,
    request: InventoryPageRequest,
  ): Observable<InventoryPage> {
    const storeId = this.auth.user()?.storeId;
    if (!storeId) {
      return of({ items: [], total: 0 });
    }

    const range = resolveOccurredAtRange(
      filters.datePreset,
      filters.customFrom,
      filters.customTo,
    );

    const query: InventoryQuery = {
      storeId,
      filters,
      range,
    };

    return this.repository.watchPage(query, sort, request);
  }

  watchSummary(filters: InventoryFilters): Observable<InventorySummary> {
    const storeId = this.auth.user()?.storeId;
    if (!storeId) {
      return of(EMPTY_INVENTORY_SUMMARY);
    }

    const range = resolveOccurredAtRange(
      filters.datePreset,
      filters.customFrom,
      filters.customTo,
    );

    const query: InventoryQuery = {
      storeId,
      filters,
      range,
    };

    if (filters.productId) {
      return combineLatest([
        this.repository.watchSummary(query),
        this.repository.watchProductHistory(storeId, filters.productId),
      ]).pipe(
        map(([summary, productHistory]) => ({
          ...summary,
          productHistory,
        })),
      );
    }

    return this.repository.watchSummary(query);
  }

  watchProducts(): Observable<readonly ProductOption[]> {
    const storeId = this.auth.user()?.storeId;
    if (!storeId) return of([]);
    return this.repository.watchProducts(storeId);
  }

  watchUnits(): Observable<readonly UnitOfMeasureOption[]> {
    return this.repository.watchUnitsOfMeasure();
  }

  watchAuditPage(
    filters: StockAdjustmentFilters,
    request: InventoryPageRequest,
  ): Observable<{ items: readonly StockAdjustmentAuditItem[]; total: number }> {
    const storeId = this.auth.user()?.storeId;
    if (!storeId) {
      return of({ items: [], total: 0 });
    }

    const range = resolveOccurredAtRange(
      filters.datePreset,
      filters.customFrom,
      filters.customTo,
    );

    const query: StockAdjustmentAuditQuery = {
      storeId,
      filters,
      range,
    };

    return this.repository.watchAuditPage(query, request);
  }

  watchAuditSummary(
    filters: StockAdjustmentFilters,
  ): Observable<StockAdjustmentAuditSummary> {
    const storeId = this.auth.user()?.storeId;
    if (!storeId) {
      return of(EMPTY_STOCK_ADJUSTMENT_SUMMARY);
    }

    const range = resolveOccurredAtRange(
      filters.datePreset,
      filters.customFrom,
      filters.customTo,
    );

    const query: StockAdjustmentAuditQuery = {
      storeId,
      filters,
      range,
    };

    return this.repository.watchAuditSummary(query);
  }

  recordAdjustment(adjustment: NewStockAdjustment): Promise<string> {
    const user = this.auth.user();
    if (!user?.storeId || !user?.id) {
      return Promise.reject(new Error("User or store session not found."));
    }
    return this.repository.recordAdjustment(user.storeId, user.id, adjustment);
  }

  async exportCsv(
    items: readonly StockMovementItem[],
    summary: InventorySummary,
    filters?: InventoryFilters,
  ): Promise<string> {
    const storeId = this.auth.user()?.storeId;
    const store = storeId ? await this.stores.findById(storeId) : null;
    const storeName = store?.name ?? "Store";
    const storeNtn = store?.ntn ?? "";

    const csvContent = buildClientInventoryReportCsv(
      items,
      summary,
      storeName,
      storeNtn,
      filters,
    );

    const filename = `inventory-report-${new Date().toISOString().slice(0, 10)}.csv`;
    return this.fileExport.saveAndNotify({
      fileName: filename,
      data: csvContent,
    });
  }

  async exportAuditCsv(
    items: readonly StockAdjustmentAuditItem[],
    summary: StockAdjustmentAuditSummary,
  ): Promise<string> {
    const storeId = this.auth.user()?.storeId;
    const store = storeId ? await this.stores.findById(storeId) : null;
    const storeName = store?.name ?? "Store";
    const storeNtn = store?.ntn ?? "";

    const csvContent = buildClientAuditReportCsv(
      items,
      summary,
      storeName,
      storeNtn,
    );

    const filename = `stocktake-audit-${new Date().toISOString().slice(0, 10)}.csv`;
    return this.fileExport.saveAndNotify({
      fileName: filename,
      data: csvContent,
    });
  }

  async printReport(
    items: readonly StockMovementItem[],
    summary: InventorySummary,
  ): Promise<void> {
    const storeId = this.auth.user()?.storeId;
    const store = storeId ? await this.stores.findById(storeId) : null;
    const printWindow = window.open("", "_blank");
    if (!printWindow) return;

    const unitTotalsHtml = summary.quantitiesByUnit
      .map(
        (u) =>
          `<li><strong>${u.unitName} (${u.unitCode}):</strong> In: ${u.quantityIn} | Out: ${u.quantityOut} | Net: ${u.netQuantity}</li>`,
      )
      .join("");

    const rowsHtml = items
      .map(
        (i) => `
        <tr>
          <td>${i.occurredAt.toLocaleString()}</td>
          <td>${i.productName} ${i.productSku ? `(${i.productSku})` : ""}</td>
          <td><span class="badge ${i.direction.toLowerCase()}">${i.movementLabel}</span></td>
          <td class="num">${i.quantityIn ? `+${i.quantityIn}` : "—"}</td>
          <td class="num">${i.quantityOut ? `-${i.quantityOut}` : "—"}</td>
          <td class="num">${i.quantityBefore} &rarr; ${i.quantityAfter} ${i.unitCode}</td>
          <td class="num">${i.costStatus === "UNKNOWN" ? "<em>UNKNOWN</em>" : i.unitCost ? `Rs ${Number(i.unitCost).toFixed(6)}` : "—"}</td>
          <td class="num">${i.valueChange ? `Rs ${i.valueChange}` : "—"}</td>
          <td>${i.sourceInvoiceNumber ?? i.sourceType}</td>
          <td>${i.partyName ?? i.staffName ?? "—"}</td>
        </tr>`,
      )
      .join("");

    printWindow.document.write(`
      <!DOCTYPE html>
      <html>
        <head>
          <title>Inventory Movement &amp; Valuation Report - ${store?.name ?? "Counter"}</title>
          <style>
            body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 24px; color: #152033; }
            h1 { margin: 0 0 4px; font-size: 20px; }
            p { margin: 2px 0; color: #64748b; font-size: 13px; }
            .summary-box { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 6px; padding: 12px 16px; margin: 16px 0; }
            table { width: 100%; border-collapse: collapse; font-size: 12px; margin-top: 16px; }
            th, td { border: 1px solid #e2e8f0; padding: 6px 8px; text-align: left; }
            th { background: #f1f5f9; font-weight: 600; }
            td.num { text-align: right; }
            .badge { display: inline-block; padding: 2px 6px; border-radius: 4px; font-size: 10px; font-weight: 700; text-transform: uppercase; }
            .badge.in { background: #ccfbf1; color: #0f766e; }
            .badge.out { background: #fee2e2; color: #b91c1c; }
            @media print {
              body { margin: 0; }
              button { display: none; }
            }
          </style>
        </head>
        <body>
          <h1>Inventory Movement &amp; Valuation Report</h1>
          <p><strong>Store:</strong> ${store?.name ?? ""} | <strong>NTN:</strong> ${store?.ntn ?? "N/A"}</p>
          <p><strong>Printed:</strong> ${new Date().toLocaleString()}</p>

          <div class="summary-box">
            <p><strong>Total movements:</strong> ${summary.movementCount}</p>
            <ul>${unitTotalsHtml}</ul>
            <p><strong>Net Value Change:</strong> Rs ${summary.netInventoryValue} (In: Rs ${summary.inventoryValueIn} | Out: Rs ${summary.inventoryValueOut})</p>
            ${summary.unknownCostCount > 0 ? `<p style="color: #b91c1c; font-weight: bold;">Warning: ${summary.unknownCostCount} transaction(s) with UNKNOWN cost</p>` : ""}
          </div>

          <table>
            <thead>
              <tr>
                <th>Time</th>
                <th>Product</th>
                <th>Movement</th>
                <th>In</th>
                <th>Out</th>
                <th>Stock Before &rarr; After</th>
                <th>Unit Cost</th>
                <th>Value Change</th>
                <th>Source / Ref</th>
                <th>Party / Staff</th>
              </tr>
            </thead>
            <tbody>
              ${rowsHtml}
            </tbody>
          </table>
          <script>
            window.onload = function() { window.print(); }
          </script>
        </body>
      </html>
    `);
    printWindow.document.close();
  }

  async printAuditReport(
    items: readonly StockAdjustmentAuditItem[],
    summary: StockAdjustmentAuditSummary,
  ): Promise<void> {
    const storeId = this.auth.user()?.storeId;
    const store = storeId ? await this.stores.findById(storeId) : null;
    const printWindow = window.open("", "_blank");
    if (!printWindow) return;

    const unitTotalsHtml = summary.quantitiesByUnit
      .map(
        (u) =>
          `<li><strong>${u.unitCode}:</strong> In: +${u.quantityIn} | Out: -${u.quantityOut} | Net: ${u.netQuantity}</li>`,
      )
      .join("");

    const rowsHtml = items
      .map(
        (i) => `
        <tr>
          <td>${i.occurredAt.toLocaleString()}</td>
          <td>${i.productName} ${i.productSku ? `(${i.productSku})` : ""}</td>
          <td><span class="badge ${i.type === "ADJUSTMENT_OUT" ? "out" : "in"}">${i.reasonLabel}</span></td>
          <td class="num font-bold">${i.type === "ADJUSTMENT_OUT" ? `-${i.quantity}` : `+${i.quantity}`} ${i.unitCode}</td>
          <td class="num">${i.quantityBefore} &rarr; ${i.quantityAfter}</td>
          <td class="num">${i.unitCost ? `Rs ${Number(i.unitCost).toFixed(6)}` : "UNKNOWN"}</td>
          <td class="num ${i.isWriteOff ? "writeoff" : ""}">${i.valueChange ? `Rs ${i.valueChange}` : "—"}</td>
          <td class="num ${i.isWriteOff ? "writeoff" : ""}">${i.isWriteOff ? `Rs ${i.writeOffAmount}` : "—"}</td>
          <td>${i.description}</td>
          <td>${i.staffName ?? "—"}</td>
        </tr>`,
      )
      .join("");

    printWindow.document.write(`
      <!DOCTYPE html>
      <html>
        <head>
          <title>Stocktake &amp; Cost Adjustment Audit Report - ${store?.name ?? "Counter"}</title>
          <style>
            body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 24px; color: #152033; }
            h1 { margin: 0 0 4px; font-size: 20px; }
            p { margin: 2px 0; color: #64748b; font-size: 13px; }
            .summary-box { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 6px; padding: 12px 16px; margin: 16px 0; }
            table { width: 100%; border-collapse: collapse; font-size: 12px; margin-top: 16px; }
            th, td { border: 1px solid #e2e8f0; padding: 6px 8px; text-align: left; }
            th { background: #f1f5f9; font-weight: 600; }
            td.num { text-align: right; }
            .writeoff { color: #dc2626; font-weight: bold; }
            .badge { display: inline-block; padding: 2px 6px; border-radius: 4px; font-size: 10px; font-weight: 700; text-transform: uppercase; }
            .badge.in { background: #ccfbf1; color: #0f766e; }
            .badge.out { background: #fee2e2; color: #b91c1c; }
            @media print {
              body { margin: 0; }
              button { display: none; }
            }
          </style>
        </head>
        <body>
          <h1>Stocktake &amp; Cost Adjustment Audit Report</h1>
          <p><strong>Store:</strong> ${store?.name ?? ""} | <strong>NTN:</strong> ${store?.ntn ?? "N/A"}</p>
          <p><strong>Printed:</strong> ${new Date().toLocaleString()}</p>

          <div class="summary-box">
            <p><strong>Total manual adjustments:</strong> ${summary.totalCount}</p>
            <p><strong class="writeoff">Total Inventory Write-offs (Damage, Loss, Shrinkage):</strong> Rs ${summary.totalWriteOffAmount} (${summary.writeOffCount} transactions)</p>
            <p><strong>Total Additions:</strong> Rs ${summary.totalAdditionAmount} | <strong>Net Value Impact:</strong> Rs ${summary.netAdjustedAmount}</p>
            <ul>${unitTotalsHtml}</ul>
          </div>

          <table>
            <thead>
              <tr>
                <th>Time</th>
                <th>Product</th>
                <th>Reason</th>
                <th>Qty</th>
                <th>Stock Before &rarr; After</th>
                <th>Unit Cost</th>
                <th>Value Change</th>
                <th>Write-off Value</th>
                <th>Note</th>
                <th>Staff</th>
              </tr>
            </thead>
            <tbody>
              ${rowsHtml}
            </tbody>
          </table>
          <script>
            window.onload = function() { window.print(); }
          </script>
        </body>
      </html>
    `);
    printWindow.document.close();
  }
}
