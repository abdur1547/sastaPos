import { Injectable, inject } from "@angular/core";
import { Observable, combineLatest, map, of } from "rxjs";

import { AuthService } from "../../core/auth/auth.service";
import { StoreRepository } from "../stores/store.repository";
import { toSqliteUtc } from "./data/inventory-row.mapper";
import {
  InventoryQuery,
  InventoryRepository,
} from "./data/inventory.repository";
import {
  DatePreset,
  EMPTY_INVENTORY_SUMMARY,
  InventoryFilters,
  InventoryPage,
  InventoryPageRequest,
  InventorySort,
  InventorySummary,
  NewStockAdjustment,
  OccurredAtRange,
  ProductOption,
  StockMovementItem,
} from "./models/inventory.model";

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

@Injectable({ providedIn: "root" })
export class InventoryService {
  private readonly repository = inject(InventoryRepository);
  private readonly auth = inject(AuthService);
  private readonly stores = inject(StoreRepository);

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
  ): Promise<void> {
    const storeId = this.auth.user()?.storeId;
    const store = storeId ? await this.stores.findById(storeId) : null;
    const rows: string[] = [];

    rows.push(`"Store:","${store?.name ?? ""}"`);
    rows.push(`"NTN:","${store?.ntn ?? ""}"`);
    rows.push(`"Report:","Inventory Movement Report"`);
    rows.push(`"Generated:","${new Date().toLocaleString()}"`);
    rows.push("");

    rows.push(
      [
        "Posting Time",
        "Product",
        "SKU",
        "Barcode",
        "Unit",
        "Movement Label",
        "Direction",
        "Qty In",
        "Qty Out",
        "Qty Before",
        "Qty After",
        "Unit Cost",
        "Value Change",
        "Value After",
        "Source Invoice",
        "Party",
        "Staff",
        "Description",
        "Reversal",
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
          item.unitName,
          item.movementLabel,
          item.direction,
          item.quantityIn ?? "",
          item.quantityOut ?? "",
          item.quantityBefore,
          item.quantityAfter,
          item.costStatus === "UNKNOWN" ? "UNKNOWN" : (item.unitCost ?? ""),
          item.valueChange ?? "",
          item.inventoryValueAfter ?? "",
          item.sourceInvoiceNumber ?? "",
          item.partyName ?? "",
          item.staffName ?? "",
          item.description,
          item.isReversal ? "YES" : "NO",
        ]
          .map((v) => `"${String(v).replace(/"/g, '""')}"`)
          .join(","),
      );
    }

    rows.push("");
    rows.push(`"Total Movements:","${summary.movementCount}"`);
    for (const u of summary.quantitiesByUnit) {
      rows.push(
        `"Quantity (${u.unitName}):","In: ${u.quantityIn}","Out: ${u.quantityOut}","Net: ${u.netQuantity}"`,
      );
    }
    rows.push(`"Inventory Value In:","Rs ${summary.inventoryValueIn}"`);
    rows.push(`"Inventory Value Out:","Rs ${summary.inventoryValueOut}"`);
    rows.push(
      `"Net Inventory Value Change:","Rs ${summary.netInventoryValue}"`,
    );
    if (summary.unknownCostCount > 0) {
      rows.push(
        `"WARNING: Movements with UNKNOWN cost:","${summary.unknownCostCount}"`,
      );
    }

    const blob = new Blob([rows.join("\r\n")], {
      type: "text/csv;charset=utf-8;",
    });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `inventory-report-${new Date().toISOString().slice(0, 10)}.csv`;
    link.click();
    URL.revokeObjectURL(url);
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
          <td class="num">${i.costStatus === "UNKNOWN" ? "<em>UNKNOWN</em>" : i.unitCost ? `Rs ${i.unitCost}` : "—"}</td>
          <td class="num">${i.valueChange ? `Rs ${i.valueChange}` : "—"}</td>
          <td>${i.sourceInvoiceNumber ?? i.description}</td>
          <td>${i.partyName ?? i.staffName ?? "—"}</td>
        </tr>`,
      )
      .join("");

    printWindow.document.write(`
      <!DOCTYPE html>
      <html>
        <head>
          <title>Inventory Movement Report - ${store?.name ?? "Counter"}</title>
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
          <h1>Inventory Movement Report</h1>
          <p><strong>Store:</strong> ${store?.name ?? ""} | <strong>NTN:</strong> ${store?.ntn ?? "N/A"}</p>
          <p><strong>Printed:</strong> ${new Date().toLocaleString()}</p>

          <div class="summary-box">
            <p><strong>Total movements:</strong> ${summary.movementCount}</p>
            <ul>${unitTotalsHtml}</ul>
            <p><strong>Value change:</strong> In: Rs ${summary.inventoryValueIn} | Out: Rs ${summary.inventoryValueOut} | Net: Rs ${summary.netInventoryValue}</p>
            ${summary.unknownCostCount > 0 ? `<p style="color: #b91c1c;"><strong>Warning:</strong> ${summary.unknownCostCount} movement(s) with UNKNOWN cost</p>` : ""}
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
}
