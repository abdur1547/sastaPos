import { Injectable, inject } from "@angular/core";
import { SqliteRecord, SqliteValue } from "@powersync/common";
import { Observable, map } from "rxjs";

import { DatabaseService } from "../../core/database/database.service";
import { fromScaled, money } from "../../shared/utils/decimal";
import { parseSqlTimestamp } from "../sales/domain/sale-date-range";
import { CustomerPersistenceError } from "./customer.errors";
import {
  CustomerLedgerEntry,
  CustomerLedgerFilters,
  CustomerLedgerPage,
  LedgerDateRange,
  LedgerPageRequest,
  LedgerSort,
  LedgerSortField,
} from "./customer-ledger.model";
import {
  CustomerStatementData,
  CustomerStatementEntry,
  computeBalanceCallout,
} from "./customer-statement.model";

export interface CustomerLedgerQuery {
  readonly customerId: string;
  readonly storeId: string;
  readonly filters: CustomerLedgerFilters;
  readonly range: LedgerDateRange;
}

/** Zone-less (synced) and `Z` (local) timestamps only compare correctly once normalised. */
const OCCURRED_AT = "datetime(l.date_created)";
const AMOUNT_CENTS = "CAST(ROUND(CAST(l.amount AS REAL) * 100) AS INTEGER)";
/**
 * Posting order. Entries written together (a sale and its payments) share a timestamp, so debits
 * come before credits to keep the running balance readable.
 */
const POSTING_ORDER = `${OCCURRED_AT}, CASE WHEN l.direction = 'DEBIT' THEN 0 ELSE 1 END, l.id`;

const SORT_COLUMNS: Record<LedgerSortField, readonly string[]> = {
  occurredAt: ["f.seq"],
  type: ["f.type COLLATE NOCASE"],
  // Natural order for same-prefix references: INV-99 before INV-100.
  referenceNumber: [
    "length(f.reference_number)",
    "f.reference_number COLLATE NOCASE",
  ],
  description: ["f.description COLLATE NOCASE"],
  debit: ["CASE WHEN f.direction = 'DEBIT' THEN f.amount_cents END"],
  credit: ["CASE WHEN f.direction = 'CREDIT' THEN f.amount_cents END"],
  balance: ["f.balance_cents"],
};

/** Read side of a customer's account history, served from the local synced database. */
@Injectable({ providedIn: "root" })
export class CustomerLedgerRepository {
  private readonly database = inject(DatabaseService);

  watchPage(
    query: CustomerLedgerQuery,
    sort: LedgerSort,
    request: LedgerPageRequest,
  ): Observable<CustomerLedgerPage> {
    const { whereSql, parameters } = buildLedgerWhere(query);
    const direction = sort.direction === "asc" ? "ASC" : "DESC";
    const orderSql = (SORT_COLUMNS[sort.field] ?? SORT_COLUMNS.occurredAt)
      .map((column) => `${column} ${direction} NULLS LAST`)
      .join(", ");
    const offset = request.pageIndex * request.pageSize;
    return this.database
      .watch(
        `WITH ledger AS (
           SELECT l.id, l.direction, l.amount, l.type, l.reference_number, l.description,
             l.voided, l.void_reason, l.sale_id, l.date_created,
             ${OCCURRED_AT} AS occurred_at,
             ${AMOUNT_CENTS} AS amount_cents,
             ROW_NUMBER() OVER (ORDER BY ${POSTING_ORDER}) AS seq,
             SUM(CASE WHEN l.direction = 'DEBIT' THEN ${AMOUNT_CENTS} ELSE -${AMOUNT_CENTS} END)
               OVER (ORDER BY ${POSTING_ORDER} ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW)
               AS balance_cents
           FROM ledger_entries l
           JOIN customers c ON c.id = l.customer_id
           WHERE l.customer_id = ? AND c.store_id = ?
         ),
         filtered AS (SELECT * FROM ledger WHERE ${whereSql})
         SELECT f.*,
           (SELECT COUNT(*) FROM filtered) AS total_count,
           (SELECT COALESCE(SUM(amount_cents), 0) FROM filtered WHERE direction = 'DEBIT') AS debit_cents,
           (SELECT COALESCE(SUM(amount_cents), 0) FROM filtered WHERE direction = 'CREDIT') AS credit_cents
         FROM filtered f
         ORDER BY ${orderSql}, f.seq ${direction}
         LIMIT ? OFFSET ?`,
        [
          query.customerId,
          query.storeId,
          ...parameters,
          request.pageSize,
          offset,
        ],
      )
      .pipe(map((rows) => toPage(rows)));
  }

  watchStatement(
    customerId: string,
    storeId: string,
    range: LedgerDateRange,
  ): Observable<CustomerStatementData> {
    const openingSql = range.from
      ? `SELECT COALESCE(SUM(CASE WHEN l.direction = 'DEBIT' THEN ${AMOUNT_CENTS} ELSE -${AMOUNT_CENTS} END), 0) AS opening_cents
         FROM ledger_entries l
         JOIN customers c ON c.id = l.customer_id
         WHERE l.customer_id = ? AND c.store_id = ? AND ${OCCURRED_AT} < ?`
      : `SELECT 0 AS opening_cents`;

    const openingParams: SqliteValue[] = range.from
      ? [customerId, storeId, range.from]
      : [];

    const txConditions = ["l.customer_id = ?", "c.store_id = ?"];
    const txParams: SqliteValue[] = [customerId, storeId];

    if (range.from) {
      txConditions.push(`${OCCURRED_AT} >= ?`);
      txParams.push(range.from);
    }
    if (range.to) {
      txConditions.push(`${OCCURRED_AT} < ?`);
      txParams.push(range.to);
    }

    const txSql = `SELECT l.id, l.direction, l.amount, l.type, l.reference_number, l.description,
                          l.voided, l.date_created,
                          ${AMOUNT_CENTS} AS amount_cents
                   FROM ledger_entries l
                   JOIN customers c ON c.id = l.customer_id
                   WHERE ${txConditions.join(" AND ")}
                   ORDER BY ${POSTING_ORDER}`;

    return this.database
      .watch(
        `WITH op AS (${openingSql})
         SELECT 'OPENING' AS row_type, op.opening_cents, NULL AS id, NULL AS direction, NULL AS amount,
                NULL AS type, NULL AS reference_number, NULL AS description, NULL AS voided, NULL AS date_created, NULL AS amount_cents
         FROM op
         UNION ALL
         SELECT 'TX' AS row_type, 0 AS opening_cents, tx.id, tx.direction, tx.amount, tx.type,
                tx.reference_number, tx.description, tx.voided, tx.date_created, tx.amount_cents
         FROM (${txSql}) tx`,
        [...openingParams, ...txParams],
      )
      .pipe(
        map((rows) => {
          let openingCents = 0n;
          let runningCents = 0n;
          let totalDebitCents = 0n;
          let totalCreditCents = 0n;
          const entries: CustomerStatementEntry[] = [];

          for (const row of rows) {
            if (row["row_type"] === "OPENING") {
              openingCents = BigInt(Math.round(Number(row["opening_cents"] ?? 0)));
              runningCents = openingCents;
              continue;
            }

            const direction = String(row["direction"]);
            const cents = BigInt(Math.round(Number(row["amount_cents"] ?? 0)));
            const amountStr = fromScaled(cents, 2);

            let debit: string | null = null;
            let credit: string | null = null;

            if (direction === "DEBIT") {
              debit = amountStr;
              totalDebitCents += cents;
              runningCents += cents;
            } else if (direction === "CREDIT") {
              credit = amountStr;
              totalCreditCents += cents;
              runningCents -= cents;
            }

            entries.push({
              id: String(row["id"]),
              occurredAt: parseSqlTimestamp(String(row["date_created"])) ?? new Date(),
              type: String(row["type"] ?? ""),
              referenceNumber: row["reference_number"] ? String(row["reference_number"]) : null,
              description: row["description"] ? String(row["description"]) : null,
              debit,
              credit,
              runningBalance: fromScaled(runningCents, 2),
              voided: Boolean(row["voided"]),
            });
          }

          const closingCents = openingCents + totalDebitCents - totalCreditCents;
          const closingBalance = fromScaled(closingCents, 2);

          return {
            summary: {
              openingBalance: fromScaled(openingCents, 2),
              closingBalance,
              totalDebits: fromScaled(totalDebitCents, 2),
              totalCredits: fromScaled(totalCreditCents, 2),
              netChange: fromScaled(totalDebitCents - totalCreditCents, 2),
              balanceCallout: computeBalanceCallout(closingBalance),
            },
            entries,
          };
        }),
      );
  }
}

/** Conditions over the `ledger` CTE columns. */
export function buildLedgerWhere(query: CustomerLedgerQuery): {
  whereSql: string;
  parameters: SqliteValue[];
} {
  const { filters, range } = query;
  const where = ["1 = 1"];
  const parameters: SqliteValue[] = [];

  if (range.from) {
    where.push("occurred_at >= ?");
    parameters.push(range.from);
  }
  if (range.to) {
    where.push("occurred_at < ?");
    parameters.push(range.to);
  }
  const search = filters.search.trim();
  if (search) {
    const pattern = likePattern(search);
    where.push(
      `(reference_number LIKE ? ESCAPE '\\' COLLATE NOCASE
        OR description LIKE ? ESCAPE '\\' COLLATE NOCASE
        OR amount LIKE ? ESCAPE '\\')`,
    );
    parameters.push(pattern, pattern, pattern);
  }
  if (filters.type !== "ALL") {
    where.push("type = ?");
    parameters.push(filters.type);
  }
  if (filters.direction !== "ALL") {
    where.push("direction = ?");
    parameters.push(filters.direction);
  }
  if (filters.status === "VOIDED") {
    where.push("COALESCE(voided, 0) = 1");
  } else if (filters.status === "ACTIVE") {
    where.push("COALESCE(voided, 0) = 0");
  }
  return { whereSql: where.join(" AND "), parameters };
}

function toPage(rows: readonly SqliteRecord[]): CustomerLedgerPage {
  const first = rows[0];
  return {
    items: rows.map(toEntry),
    total: first ? Number(first["total_count"]) : 0,
    totalDebit: centsToMoney(first?.["debit_cents"] ?? 0, "debit_cents"),
    totalCredit: centsToMoney(first?.["credit_cents"] ?? 0, "credit_cents"),
  };
}

function toEntry(row: SqliteRecord): CustomerLedgerEntry {
  const direction = requiredText(row["direction"], "direction");
  if (direction !== "DEBIT" && direction !== "CREDIT") {
    throw new CustomerPersistenceError(
      `Unexpected ledger direction "${direction}" in local storage.`,
    );
  }
  const occurredAt = parseSqlTimestamp(
    requiredText(row["date_created"], "date_created"),
  );
  if (!occurredAt) {
    throw new CustomerPersistenceError(
      "Invalid ledger date_created in local storage.",
    );
  }
  return {
    id: requiredText(row["id"], "id"),
    occurredAt,
    direction,
    type: requiredText(row["type"], "type"),
    amount: requiredMoney(row["amount"], "amount"),
    referenceNumber: nullableText(row["reference_number"], "reference_number"),
    description: nullableText(row["description"], "description"),
    voided: Number(row["voided"] ?? 0) === 1,
    voidReason: nullableText(row["void_reason"], "void_reason"),
    saleId: nullableText(row["sale_id"], "sale_id"),
    balanceAfter: centsToMoney(row["balance_cents"], "balance_cents"),
  };
}

function likePattern(search: string): string {
  return `%${search.replace(/[\\%_]/g, "\\$&")}%`;
}

function requiredText(value: SqliteValue | undefined, column: string): string {
  if (typeof value !== "string" || value === "") {
    throw new CustomerPersistenceError(
      `Expected text in local ledger column "${column}".`,
    );
  }
  return value;
}

function nullableText(
  value: SqliteValue | undefined,
  column: string,
): string | null {
  return value === null || value === undefined
    ? null
    : requiredText(value, column);
}

function requiredMoney(value: SqliteValue | undefined, column: string): string {
  try {
    return money(
      typeof value === "number" ? value : requiredText(value, column),
    );
  } catch {
    throw new CustomerPersistenceError(
      `Invalid ledger ${column} in local storage.`,
    );
  }
}

function centsToMoney(value: SqliteValue | undefined, column: string): string {
  if (typeof value !== "number" && typeof value !== "bigint") {
    throw new CustomerPersistenceError(
      `Invalid ledger ${column} in local storage.`,
    );
  }
  return fromScaled(BigInt(value), 2);
}
