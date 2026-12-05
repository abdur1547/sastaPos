import { Injectable, inject } from "@angular/core";
import { SqliteRecord, SqliteValue } from "@powersync/common";
import { Observable, combineLatest, map, of, switchMap } from "rxjs";

import { DatabaseService } from "../../../core/database/database.service";
import { parseSqlTimestamp } from "../../sales/domain/sale-date-range";
import {
  CashierOption,
  EMPTY_SALES_REPORT_DATA,
  SalesReportData,
  SalesReportFilters,
  SalesReportLineItem,
  SalesReportRefund,
  SalesReportSaleItem,
  SalesReportSummary,
} from "../models/sales-report.model";
import { resolveReportDateRange } from "../domain/sales-report-utils";

@Injectable({ providedIn: "root" })
export class SalesReportRepository {
  private readonly database = inject(DatabaseService);

  watchSalesReport(
    storeId: string,
    filters: SalesReportFilters,
  ): Observable<SalesReportData> {
    const range = resolveReportDateRange(
      filters.datePreset,
      filters.customFrom,
      filters.customTo,
    );

    const conditions: string[] = ["s.store_id = ?"];
    const params: SqliteValue[] = [storeId];

    if (filters.status === "COMPLETED") {
      conditions.push("s.status = 'COMPLETED'");
    } else if (filters.status === "VOIDED") {
      conditions.push("s.status = 'VOIDED'");
    } else {
      conditions.push("s.status IN ('COMPLETED', 'VOIDED')");
    }

    if (filters.search && filters.search.trim()) {
      const term = `%${filters.search.trim()}%`;
      conditions.push("(s.invoice_number LIKE ? OR c.name LIKE ?)");
      params.push(term, term);
    }

    if (range.fromSql) {
      conditions.push("datetime(s.sold_at) >= ?");
      params.push(range.fromSql);
    }
    if (range.toSql) {
      conditions.push("datetime(s.sold_at) < ?");
      params.push(range.toSql);
    }
    if (filters.cashierId) {
      conditions.push("s.user_id = ?");
      params.push(filters.cashierId);
    }
    if (filters.customerId) {
      conditions.push("s.customer_id = ?");
      params.push(filters.customerId);
    }
    if (filters.saleType !== "ALL") {
      conditions.push("s.sale_type = ?");
      params.push(filters.saleType);
    }
    if (filters.paymentMethod !== "ALL") {
      conditions.push(
        "EXISTS (SELECT 1 FROM payments p WHERE p.sale_id = s.id AND p.method = ?)",
      );
      params.push(filters.paymentMethod);
    }

    const whereSql = conditions.join(" AND ");

    // Query sales with FBR sync status
    const sales$ = this.database.watch(
      `SELECT s.id, s.invoice_number, s.sold_at, s.status, s.sale_type,
              s.total_amount, s.total_paid, s.remaining, s.discount_amount,
              s.tax_amount, s.customer_id, c.name AS customer_name,
              s.user_id, u.name AS cashier_name,
              fd.state AS fbr_document_state,
              fd.fbr_invoice_id AS fbr_invoice_id,
              fi.id AS fbr_intent_id
       FROM sales s
       LEFT JOIN customers c ON c.id = s.customer_id
       LEFT JOIN users u ON u.id = s.user_id
       LEFT JOIN fbr_documents fd ON fd.sale_id = s.id AND fd.source_kind = 'SALE'
       LEFT JOIN fbr_reporting_intents fi ON fi.sale_id = s.id AND fi.source_kind = 'SALE' AND fi.reporting_enabled = 1
       WHERE ${whereSql}
       ORDER BY datetime(s.sold_at) DESC, s.id DESC`,
      params,
    );

    // Query voided sales / returns for the strip
    const voidConditions: string[] = ["s.store_id = ?", "s.status = 'VOIDED'"];
    const voidParams: SqliteValue[] = [storeId];
    if (range.fromSql) {
      voidConditions.push("datetime(s.sold_at) >= ?");
      voidParams.push(range.fromSql);
    }
    if (range.toSql) {
      voidConditions.push("datetime(s.sold_at) < ?");
      voidParams.push(range.toSql);
    }
    const voids$ = this.database.watch(
      `SELECT s.id, s.invoice_number, s.sold_at, s.voided_at, s.void_reason,
              s.total_amount, c.name AS customer_name
       FROM sales s
       LEFT JOIN customers c ON c.id = s.customer_id
       WHERE ${voidConditions.join(" AND ")}
       ORDER BY datetime(COALESCE(s.voided_at, s.sold_at)) DESC`,
      voidParams,
    );

    return combineLatest([sales$, voids$]).pipe(
      switchMap(([saleRows, voidRows]) => {
        if (saleRows.length === 0 && voidRows.length === 0) {
          return of(EMPTY_SALES_REPORT_DATA);
        }

        const saleIds = saleRows.map((r) => String(r["id"]));
        const items$ =
          saleIds.length > 0
            ? this.database.watch(
                `SELECT i.id, i.sale_id, i.pct_code, i.product_name, i.quantity,
                        i.unit_price, i.discount_amount, i.tax_rate, i.sales_tax_rate,
                        i.line_total
                 FROM sale_items i
                 WHERE i.sale_id IN (${saleIds.map(() => "?").join(",")})
                 ORDER BY i.date_created ASC, i.id ASC`,
                saleIds,
              )
            : of<SqliteRecord[]>([]);

        const payments$ =
          saleIds.length > 0
            ? this.database.watch(
                `SELECT p.id, p.sale_id, p.method, p.amount, p.voided
                 FROM payments p
                 WHERE p.sale_id IN (${saleIds.map(() => "?").join(",")})`,
                saleIds,
              )
            : of<SqliteRecord[]>([]);

        return combineLatest([items$, payments$]).pipe(
          map(([itemRows, paymentRows]) => {
            // Group items by sale_id
            const itemsBySale = new Map<string, SalesReportLineItem[]>();
            for (const row of itemRows) {
              const saleId = String(row["sale_id"]);
              const list = itemsBySale.get(saleId) ?? [];
              list.push({
                id: String(row["id"]),
                pctCode: row["pct_code"] ? String(row["pct_code"]) : "",
                productName: String(row["product_name"] ?? "Item"),
                quantity: String(row["quantity"] ?? "0"),
                unitPrice: String(row["unit_price"] ?? "0.00"),
                discountAmount: String(row["discount_amount"] ?? "0.00"),
                taxRate: String(row["tax_rate"] ?? row["sales_tax_rate"] ?? "0"),
                lineTotal: String(row["line_total"] ?? "0.00"),
              });
              itemsBySale.set(saleId, list);
            }

            // Calculate cash collected
            let cashCollectedNum = 0;
            for (const p of paymentRows) {
              if (!p["voided"] && p["method"] === "CASH") {
                cashCollectedNum += Number(p["amount"] ?? 0);
              }
            }

            let totalSalesNum = 0;
            let creditAddedNum = 0;
            let discountsNum = 0;
            let taxNum = 0;
            let completedSalesCount = 0;

            const sales: SalesReportSaleItem[] = saleRows.map((row, idx) => {
              const id = String(row["id"]);
              const status = (row["status"] as "COMPLETED" | "VOIDED") ?? "COMPLETED";
              const amount = String(row["total_amount"] ?? "0.00");
              const paid = String(row["total_paid"] ?? "0.00");
              const rem = String(row["remaining"] ?? "0.00");
              const disc = Number(row["discount_amount"] ?? 0);
              const tx = Number(row["tax_amount"] ?? 0);

              if (status === "COMPLETED") {
                completedSalesCount++;
                totalSalesNum += Number(amount);
                discountsNum += disc;
                taxNum += tx;
                if (Number(rem) > 0) {
                  creditAddedNum += Number(rem);
                }
              }

              const docState = row["fbr_document_state"] ? String(row["fbr_document_state"]) : null;
              const fbrInvoiceId = row["fbr_invoice_id"] ? String(row["fbr_invoice_id"]) : null;
              const intentId = row["fbr_intent_id"] ? String(row["fbr_intent_id"]) : null;

              let fbrStatus: "PENDING_UPLOAD" | "NEEDS_ATTENTION" | "FISCAL_ACCEPTED" | null = null;
              if (docState === "ACCEPTED") {
                fbrStatus = "FISCAL_ACCEPTED";
              } else if (
                docState === "NEEDS_ATTENTION" ||
                docState === "REJECTED" ||
                docState === "FAILED_NOT_SENT" ||
                docState === "OUTCOME_UNKNOWN"
              ) {
                fbrStatus = "NEEDS_ATTENTION";
              } else if (docState === "READY" || docState === "SENDING") {
                fbrStatus = "PENDING_UPLOAD";
              } else if (intentId !== null && docState === null) {
                fbrStatus = "PENDING_UPLOAD";
              }

              return {
                index: idx + 1,
                id,
                invoiceNumber: String(row["invoice_number"] ?? ""),
                soldAt: parseSqlTimestamp(String(row["sold_at"])) ?? new Date(),
                status,
                customerName: row["customer_name"]
                  ? String(row["customer_name"])
                  : "Walk-in Customer",
                cashierName: row["cashier_name"]
                  ? String(row["cashier_name"])
                  : "—",
                amount,
                paid,
                remaining: rem,
                saleType: (row["sale_type"] as "DEBIT" | "CREDIT") ?? "DEBIT",
                fbrStatus,
                fbrInvoiceId,
                items: itemsBySale.get(id) ?? [],
              };
            });

            const refunds: SalesReportRefund[] = voidRows.map((row) => ({
              id: String(row["id"]),
              originalInvoiceNumber: String(row["invoice_number"] ?? ""),
              eventDate:
                parseSqlTimestamp(
                  String(row["voided_at"] ?? row["sold_at"]),
                ) ?? new Date(),
              customerName: row["customer_name"]
                ? String(row["customer_name"])
                : "Walk-in Customer",
              reason: row["void_reason"]
                ? String(row["void_reason"])
                : "Sale Voided",
              amount: String(row["total_amount"] ?? "0.00"),
              type: "VOID_RETURN",
            }));

            const summary: SalesReportSummary = {
              totalSales: totalSalesNum.toFixed(2),
              cashCollected: cashCollectedNum.toFixed(2),
              creditAdded: creditAddedNum.toFixed(2),
              discountsGiven: discountsNum.toFixed(2),
              taxCollected: taxNum.toFixed(2),
              salesCount: completedSalesCount,
            };

            return { summary, sales, refunds };
          }),
        );
      }),
    );
  }

  watchCashiers(storeId: string): Observable<readonly CashierOption[]> {
    return this.database
      .watch(
        "SELECT id, name FROM users WHERE store_id = ? ORDER BY name COLLATE NOCASE, id",
        [storeId],
      )
      .pipe(
        map((rows) =>
          rows.map((row) => ({
            id: String(row["id"]),
            name: row["name"] ? String(row["name"]) : "Unnamed user",
          })),
        ),
      );
  }

  watchCustomers(
    storeId: string,
  ): Observable<readonly { id: string; name: string }[]> {
    return this.database
      .watch(
        "SELECT id, name FROM customers WHERE store_id = ? ORDER BY name COLLATE NOCASE, id",
        [storeId],
      )
      .pipe(
        map((rows) =>
          rows.map((row) => ({
            id: String(row["id"]),
            name: String(row["name"] ?? "Customer"),
          })),
        ),
      );
  }
}

