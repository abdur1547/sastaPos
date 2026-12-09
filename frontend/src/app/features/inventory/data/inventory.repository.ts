import { Injectable, inject } from "@angular/core";
import { SqliteValue } from "@powersync/common";
import { Observable, map } from "rxjs";

import { DatabaseService } from "../../../core/database/database.service";
import {
  CostStatus,
  InventoryFilters,
  InventoryPage,
  InventoryPageRequest,
  InventorySort,
  InventorySortField,
  InventorySummary,
  NewStockAdjustment,
  OccurredAtRange,
  ProductOption,
  ProductValuationHistory,
  StockAdjustmentAuditItem,
  StockAdjustmentAuditSummary,
  StockAdjustmentFilters,
  StockMovementReason,
  StockMovementType,
  UnitOfMeasureOption,
  UnitQuantitySummary,
} from "../models/inventory.model";
import { mapStockMovementRow } from "./inventory-row.mapper";

export interface InventoryQuery {
  readonly storeId: string;
  readonly filters: InventoryFilters;
  readonly range: OccurredAtRange;
}

export interface StockAdjustmentAuditQuery {
  readonly storeId: string;
  readonly filters: StockAdjustmentFilters;
  readonly range: OccurredAtRange;
}

const FROM_SQL = `
  FROM stock_movements m
  JOIN products p ON p.id = m.product_id
  JOIN units_of_measures u ON u.id = p.units_of_measure_id
  LEFT JOIN users usr ON usr.id = m.user_id
  LEFT JOIN sales s ON s.id = m.sale_id
  LEFT JOIN customers c ON c.id = s.customer_id
`;

const OCCURRED_AT_SQL = "datetime(COALESCE(m.occurred_at, m.date_created))";

const SORT_COLUMNS: Record<InventorySortField, string> = {
  occurredAt: OCCURRED_AT_SQL,
  productName: "p.name COLLATE NOCASE",
  type: "m.type",
  quantity: "CAST(m.quantity AS REAL)",
  quantityAfter: "CAST(m.quantity_after AS REAL)",
  unitCost: "CAST(COALESCE(m.unit_cost, 0) AS REAL)",
  valueChange: "CAST(COALESCE(m.value_change, 0) AS REAL)",
  inventoryValueAfter: "CAST(COALESCE(m.inventory_value_after, 0) AS REAL)",
};

const IN_TYPES = ["STOCK_IN", "PURCHASE", "SALE_RETURN", "ADJUSTMENT_IN"];
const OUT_TYPES = ["SALE", "PURCHASE_RETURN", "ADJUSTMENT_OUT"];

function buildWhere(query: InventoryQuery): {
  whereSql: string;
  parameters: SqliteValue[];
} {
  const where: string[] = ["m.store_id = ?"];
  const parameters: SqliteValue[] = [query.storeId];

  const { filters, range } = query;

  if (range.from) {
    where.push(`${OCCURRED_AT_SQL} >= datetime(?)`);
    parameters.push(range.from);
  }
  if (range.to) {
    where.push(`${OCCURRED_AT_SQL} < datetime(?)`);
    parameters.push(range.to);
  }

  if (filters.productId) {
    where.push("m.product_id = ?");
    parameters.push(filters.productId);
  }

  if (filters.unitOfMeasureId) {
    where.push("p.units_of_measure_id = ?");
    parameters.push(filters.unitOfMeasureId);
  }

  if (filters.type !== "ALL") {
    where.push("m.type = ?");
    parameters.push(filters.type);
  }

  if (filters.direction === "IN") {
    where.push(`m.type IN (${IN_TYPES.map(() => "?").join(", ")})`);
    parameters.push(...IN_TYPES);
  } else if (filters.direction === "OUT") {
    where.push(`m.type IN (${OUT_TYPES.map(() => "?").join(", ")})`);
    parameters.push(...OUT_TYPES);
  }

  if (filters.reason !== "ALL") {
    where.push("m.reason = ?");
    parameters.push(filters.reason);
  }

  if (filters.costStatus !== "ALL") {
    where.push("m.cost_status = ?");
    parameters.push(filters.costStatus);
  }

  if (filters.reversalOnly) {
    where.push("m.reversal_of_movement_id IS NOT NULL");
  }

  if (filters.search.trim()) {
    const term = `%${filters.search.trim()}%`;
    where.push(`(
      p.name LIKE ? OR
      p.sku LIKE ? OR
      p.barcode LIKE ? OR
      p.pct_code LIKE ? OR
      s.invoice_number LIKE ? OR
      c.name LIKE ? OR
      m.description LIKE ?
    )`);
    parameters.push(term, term, term, term, term, term, term);
  }

  return {
    whereSql: where.join(" AND "),
    parameters,
  };
}

function buildAuditWhere(query: StockAdjustmentAuditQuery): {
  whereSql: string;
  parameters: SqliteValue[];
} {
  const where: string[] = [
    "m.store_id = ?",
    "(m.type IN ('ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'STOCK_IN') OR m.reason IS NOT NULL)",
  ];
  const parameters: SqliteValue[] = [query.storeId];
  const { filters, range } = query;

  if (range.from) {
    where.push(`${OCCURRED_AT_SQL} >= datetime(?)`);
    parameters.push(range.from);
  }
  if (range.to) {
    where.push(`${OCCURRED_AT_SQL} < datetime(?)`);
    parameters.push(range.to);
  }

  if (filters.productId) {
    where.push("m.product_id = ?");
    parameters.push(filters.productId);
  }

  if (filters.reason !== "ALL") {
    where.push("m.reason = ?");
    parameters.push(filters.reason);
  }

  if (filters.direction === "IN") {
    where.push("m.type IN ('ADJUSTMENT_IN', 'STOCK_IN')");
  } else if (filters.direction === "OUT") {
    where.push("m.type = 'ADJUSTMENT_OUT'");
  }

  if (filters.search.trim()) {
    const term = `%${filters.search.trim()}%`;
    where.push(`(
      p.name LIKE ? OR
      p.sku LIKE ? OR
      p.barcode LIKE ? OR
      m.description LIKE ? OR
      usr.name LIKE ?
    )`);
    parameters.push(term, term, term, term, term);
  }

  return {
    whereSql: where.join(" AND "),
    parameters,
  };
}

@Injectable({ providedIn: "root" })
export class InventoryRepository {
  private readonly database = inject(DatabaseService);

  watchPage(
    query: InventoryQuery,
    sort: InventorySort,
    request: InventoryPageRequest,
  ): Observable<InventoryPage> {
    const { whereSql, parameters } = buildWhere(query);
    const direction = sort.direction === "asc" ? "ASC" : "DESC";
    const sortExpr = SORT_COLUMNS[sort.field] ?? SORT_COLUMNS.occurredAt;
    const orderSql = `${sortExpr} ${direction}, m.id ${direction}`;
    const offset = request.pageIndex * request.pageSize;

    const sql = `
      SELECT
        m.id, m.type, m.quantity, m.quantity_before, m.quantity_after,
        m.description, m.occurred_at, m.reason, m.unit_cost, m.value_change,
        m.inventory_value_before, m.inventory_value_after,
        m.average_cost_before, m.average_cost_after, m.cost_status,
        m.reversal_of_movement_id, m.sale_id, m.user_id, m.product_id,
        m.date_created,
        p.name AS product_name, p.sku AS product_sku, p.barcode AS product_barcode,
        p.pct_code AS product_pct_code,
        u.name AS unit_name, u.code AS unit_code, u.allows_fraction,
        s.invoice_number AS sale_invoice_number,
        c.name AS customer_name,
        usr.name AS user_name,
        (SELECT COUNT(*) ${FROM_SQL} WHERE ${whereSql}) AS total_count
      ${FROM_SQL}
      WHERE ${whereSql}
      ORDER BY ${orderSql}
      LIMIT ? OFFSET ?
    `;

    return this.database
      .watch(sql, [...parameters, ...parameters, request.pageSize, offset])
      .pipe(
        map((rows) => {
          if (rows.length === 0) {
            return { items: [], total: 0 };
          }
          const total = Number(rows[0]["total_count"] ?? 0);
          const items = rows.map((r) => mapStockMovementRow(r));
          return { items, total };
        }),
      );
  }

  watchSummary(query: InventoryQuery): Observable<InventorySummary> {
    const { whereSql, parameters } = buildWhere(query);

    const summarySql = `
      SELECT
        COUNT(*) AS movement_count,
        u.id AS unit_id,
        u.name AS unit_name,
        u.code AS unit_code,
        printf('%.2f', COALESCE(SUM(CASE WHEN m.type IN ('STOCK_IN', 'PURCHASE', 'SALE_RETURN', 'ADJUSTMENT_IN') THEN CAST(m.quantity AS REAL) ELSE 0 END), 0)) AS quantity_in,
        printf('%.2f', COALESCE(SUM(CASE WHEN m.type IN ('SALE', 'PURCHASE_RETURN', 'ADJUSTMENT_OUT') THEN CAST(m.quantity AS REAL) ELSE 0 END), 0)) AS quantity_out,
        printf('%.2f', COALESCE(SUM(CASE WHEN m.cost_status = 'KNOWN' AND CAST(m.value_change AS REAL) > 0 THEN CAST(m.value_change AS REAL) ELSE 0 END), 0)) AS val_in,
        printf('%.2f', COALESCE(SUM(CASE WHEN m.cost_status = 'KNOWN' AND CAST(m.value_change AS REAL) < 0 THEN ABS(CAST(m.value_change AS REAL)) ELSE 0 END), 0)) AS val_out,
        COALESCE(SUM(CASE WHEN m.cost_status = 'UNKNOWN' THEN 1 ELSE 0 END), 0) AS unknown_count
      ${FROM_SQL}
      WHERE ${whereSql}
      GROUP BY u.id
    `;

    return this.database.watch(summarySql, parameters).pipe(
      map((rows) => {
        let movementCount = 0;
        let totalValIn = 0;
        let totalValOut = 0;
        let unknownCostCount = 0;
        const quantitiesByUnit: UnitQuantitySummary[] = [];

        for (const r of rows) {
          const mCount = Number(r["movement_count"] ?? 0);
          movementCount += mCount;
          const qIn = Number(r["quantity_in"] ?? 0);
          const qOut = Number(r["quantity_out"] ?? 0);
          const net = qIn - qOut;
          totalValIn += Number(r["val_in"] ?? 0);
          totalValOut += Number(r["val_out"] ?? 0);
          unknownCostCount += Number(r["unknown_count"] ?? 0);

          quantitiesByUnit.push({
            unitId: String(r["unit_id"]),
            unitName: String(r["unit_name"]),
            unitCode: String(r["unit_code"]),
            quantityIn: qIn.toFixed(2),
            quantityOut: qOut.toFixed(2),
            netQuantity: net.toFixed(2),
          });
        }

        const netVal = totalValIn - totalValOut;

        return {
          movementCount,
          quantitiesByUnit,
          inventoryValueIn: totalValIn.toFixed(2),
          inventoryValueOut: totalValOut.toFixed(2),
          netInventoryValue: netVal.toFixed(2),
          unknownCostCount,
          productHistory: null,
        };
      }),
    );
  }

  watchProductHistory(
    storeId: string,
    productId: string,
  ): Observable<ProductValuationHistory | null> {
    return this.database
      .watch(
        `SELECT
           p.id, p.name, p.stock_quantity, p.inventory_value, p.average_cost
         FROM products p
         WHERE p.id = ? AND p.store_id = ?`,
        [productId, storeId],
      )
      .pipe(
        map((rows) => {
          if (rows.length === 0) return null;
          const p = rows[0];
          return {
            productId: String(p["id"]),
            productName: String(p["name"]),
            currentStockQuantity: Number(p["stock_quantity"] ?? 0).toFixed(2),
            currentInventoryValue: p["inventory_value"]
              ? Number(p["inventory_value"]).toFixed(2)
              : null,
            currentAverageCost: p["average_cost"]
              ? Number(p["average_cost"]).toFixed(4)
              : null,
            openingQuantity: null,
            closingQuantity: null,
            openingValue: null,
            closingValue: null,
          };
        }),
      );
  }

  watchProducts(storeId: string): Observable<readonly ProductOption[]> {
    return this.database
      .watch(
        `SELECT
           p.id, p.name, p.sku, p.barcode, p.stock_quantity,
           p.average_cost, p.inventory_value, p.cost_status,
           u.code AS unit_code, u.allows_fraction
         FROM products p
         JOIN units_of_measures u ON u.id = p.units_of_measure_id
         WHERE p.store_id = ?
         ORDER BY p.name COLLATE NOCASE ASC`,
        [storeId],
      )
      .pipe(
        map((rows) =>
          rows.map((r) => ({
            id: String(r["id"]),
            name: String(r["name"]),
            sku: r["sku"] ? String(r["sku"]) : null,
            barcode: r["barcode"] ? String(r["barcode"]) : null,
            stockQuantity: Number(r["stock_quantity"] ?? 0).toFixed(2),
            unitCode: String(r["unit_code"]),
            allowsFraction: Boolean(r["allows_fraction"]),
            averageCost: r["average_cost"] ? String(r["average_cost"]) : null,
            inventoryValue: r["inventory_value"]
              ? String(r["inventory_value"])
              : null,
            costStatus: ((r["cost_status"] as string) ??
              "UNKNOWN") as CostStatus,
          })),
        ),
      );
  }

  recordAdjustment(
    storeId: string,
    userId: string,
    adjustment: NewStockAdjustment,
  ): Promise<string> {
    return this.database.writeTransaction(async (tx) => {
      const productRow = await tx.getOptional<{
        id: string;
        name: string;
        stock_quantity: string;
        average_cost: string | null;
        inventory_value: string | null;
        cost_status: string;
        allows_fraction: number;
      }>(
        `SELECT p.id, p.name, p.stock_quantity, p.average_cost, p.inventory_value, p.cost_status,
                u.allows_fraction
         FROM products p
         JOIN units_of_measures u ON u.id = p.units_of_measure_id
         WHERE p.id = ? AND p.store_id = ?`,
        [adjustment.productId, storeId],
      );

      if (!productRow) {
        throw new Error("Product not found in this store.");
      }

      const requestedQty = Number(adjustment.quantity);
      if (requestedQty <= 0 || Number.isNaN(requestedQty)) {
        throw new Error("Quantity must be greater than zero.");
      }

      if (!productRow.allows_fraction && !Number.isInteger(requestedQty)) {
        throw new Error(
          "This product unit does not allow fractional quantities.",
        );
      }

      const currentQty = Number(productRow.stock_quantity ?? 0);
      const isOut = adjustment.type === "ADJUSTMENT_OUT";

      if (isOut && currentQty < requestedQty) {
        throw new Error(
          `Insufficient stock: available ${currentQty.toFixed(2)}, requested ${requestedQty.toFixed(2)}`,
        );
      }

      const newQty = isOut
        ? currentQty - requestedQty
        : currentQty + requestedQty;

      const currentVal =
        productRow.inventory_value != null
          ? Number(productRow.inventory_value)
          : null;
      const currentAvg =
        productRow.average_cost != null
          ? Number(productRow.average_cost)
          : null;

      let valueChange: number | null = null;
      let newInventoryValue: number | null = null;
      let newAverageCost: number | null = null;
      let costStatus: CostStatus =
        (productRow.cost_status as CostStatus) ?? "UNKNOWN";
      let movementUnitCost: number | null = null;

      if (!isOut) {
        // ADJUSTMENT_IN
        if (adjustment.unitCost != null && adjustment.unitCost !== "") {
          movementUnitCost = Number(adjustment.unitCost);
          const additionCost = requestedQty * movementUnitCost;
          valueChange = additionCost;

          if (currentVal != null) {
            newInventoryValue = currentVal + additionCost;
            newAverageCost = newQty > 0 ? newInventoryValue / newQty : 0;
            costStatus = "KNOWN";
          } else {
            newInventoryValue = additionCost;
            newAverageCost = newQty > 0 ? newInventoryValue / newQty : 0;
            costStatus = "KNOWN";
          }
        } else {
          costStatus = "UNKNOWN";
        }
      } else {
        // ADJUSTMENT_OUT uses current carrying cost
        if (currentAvg != null && currentVal != null) {
          movementUnitCost = currentAvg;
          if (newQty === 0) {
            valueChange = -currentVal;
            newInventoryValue = 0;
            newAverageCost = 0;
          } else {
            const removedCost =
              Math.round(requestedQty * currentAvg * 100) / 100;
            const clampedCost = Math.min(removedCost, currentVal);
            valueChange = -clampedCost;
            newInventoryValue = Math.max(0, currentVal - clampedCost);
            newAverageCost = newQty > 0 ? newInventoryValue / newQty : 0;
          }
          costStatus = "KNOWN";
        } else {
          costStatus = "UNKNOWN";
        }
      }

      const movementId = globalThis.crypto.randomUUID();
      const nowIso = new Date().toISOString();

      await tx.execute(
        `INSERT INTO stock_movements (
          id, type, quantity, quantity_before, quantity_after, description,
          occurred_at, reason, unit_cost, value_change,
          inventory_value_before, inventory_value_after,
          average_cost_before, average_cost_after, cost_status,
          reversal_of_movement_id, product_id, user_id,
          store_id, date_created, last_updated
        ) VALUES (
          ?, ?, ?, ?, ?, ?,
          ?, ?, ?, ?,
          ?, ?,
          ?, ?, ?,
          NULL, ?, ?,
          ?, ?, ?
        )`,
        [
          movementId,
          adjustment.type,
          requestedQty.toFixed(2),
          currentQty.toFixed(2),
          newQty.toFixed(2),
          adjustment.description.trim(),
          nowIso,
          adjustment.reason,
          movementUnitCost != null ? movementUnitCost.toFixed(6) : null,
          valueChange != null ? valueChange.toFixed(2) : null,
          currentVal != null ? currentVal.toFixed(2) : null,
          newInventoryValue != null ? newInventoryValue.toFixed(2) : null,
          currentAvg != null ? currentAvg.toFixed(6) : null,
          newAverageCost != null ? newAverageCost.toFixed(6) : null,
          costStatus,
          adjustment.productId,
          userId,
          storeId,
          nowIso,
          nowIso,
        ],
      );

      await tx.execute(
        `UPDATE products
         SET stock_quantity = ?,
             average_cost = ?,
             inventory_value = ?,
             cost_status = ?,
             last_updated = ?
         WHERE id = ? AND store_id = ?`,
        [
          newQty.toFixed(2),
          newAverageCost != null ? newAverageCost.toFixed(6) : null,
          newInventoryValue != null ? newInventoryValue.toFixed(2) : null,
          costStatus,
          nowIso,
          adjustment.productId,
          storeId,
        ],
      );

      return movementId;
    });
  }

  watchUnitsOfMeasure(): Observable<readonly UnitOfMeasureOption[]> {
    return this.database
      .watch(
        `SELECT id, name, code FROM units_of_measures WHERE is_active = 1 ORDER BY name ASC`,
        [],
      )
      .pipe(
        map((rows) =>
          rows.map((r) => ({
            id: String(r["id"]),
            name: String(r["name"]),
            code: String(r["code"]),
          })),
        ),
      );
  }

  watchAuditPage(
    query: StockAdjustmentAuditQuery,
    request: InventoryPageRequest,
  ): Observable<{ items: readonly StockAdjustmentAuditItem[]; total: number }> {
    const { whereSql, parameters } = buildAuditWhere(query);
    const offset = request.pageIndex * request.pageSize;

    const sql = `
      SELECT
        m.id, m.type, m.quantity, m.quantity_before, m.quantity_after,
        m.description, m.occurred_at, m.reason, m.unit_cost, m.value_change,
        m.inventory_value_before, m.inventory_value_after,
        m.average_cost_before, m.average_cost_after, m.cost_status,
        m.date_created,
        p.id AS product_id, p.name AS product_name, p.sku AS product_sku, p.barcode AS product_barcode,
        u.code AS unit_code,
        usr.name AS user_name,
        (SELECT COUNT(*) ${FROM_SQL} WHERE ${whereSql}) AS total_count
      ${FROM_SQL}
      WHERE ${whereSql}
      ORDER BY ${OCCURRED_AT_SQL} DESC, m.id DESC
      LIMIT ? OFFSET ?
    `;

    return this.database
      .watch(sql, [...parameters, ...parameters, request.pageSize, offset])
      .pipe(
        map((rows) => {
          if (rows.length === 0) {
            return { items: [], total: 0 };
          }
          const total = Number(rows[0]["total_count"] ?? 0);
          const reasonLabels: Record<StockMovementReason, string> = {
            RESTOCK: "Restock",
            OPENING_STOCK: "Opening Stock",
            STOCKTAKE: "Stocktake Count",
            DAMAGE: "Damage / Spoilage",
            LOSS: "Loss / Shrinkage",
            OTHER: "Manual Adjustment",
          };

          const items: StockAdjustmentAuditItem[] = rows.map((r) => {
            const rawType = String(r["type"]) as StockMovementType;
            const reason = (r["reason"] as StockMovementReason) ?? "OTHER";
            const qBefore = Number(r["quantity_before"] ?? 0);
            const qAfter = Number(r["quantity_after"] ?? 0);
            const valChange =
              r["value_change"] != null ? Number(r["value_change"]) : null;

            const isWriteOff =
              rawType === "ADJUSTMENT_OUT" ||
              reason === "DAMAGE" ||
              reason === "LOSS" ||
              (reason === "STOCKTAKE" && qAfter < qBefore);

            const writeOffAmount =
              isWriteOff && valChange != null
                ? Math.abs(valChange).toFixed(2)
                : "0.00";

            const occurredDate = r["occurred_at"]
              ? new Date(String(r["occurred_at"]))
              : r["date_created"]
                ? new Date(String(r["date_created"]))
                : new Date();

            return {
              id: String(r["id"]),
              occurredAt: occurredDate,
              type: rawType,
              reason,
              reasonLabel: reasonLabels[reason] ?? "Manual Adjustment",
              productId: String(r["product_id"]),
              productName: String(r["product_name"]),
              productSku: r["product_sku"] ? String(r["product_sku"]) : null,
              productBarcode: r["product_barcode"]
                ? String(r["product_barcode"])
                : null,
              unitCode: String(r["unit_code"]),
              quantity: Number(r["quantity"] ?? 0).toFixed(2),
              quantityBefore: qBefore.toFixed(2),
              quantityAfter: qAfter.toFixed(2),
              unitCost:
                r["unit_cost"] != null
                  ? Number(r["unit_cost"]).toFixed(6)
                  : null,
              valueChange: valChange != null ? valChange.toFixed(2) : null,
              isWriteOff,
              writeOffAmount,
              description: String(r["description"] ?? ""),
              staffName: r["user_name"] ? String(r["user_name"]) : null,
            };
          });

          return { items, total };
        }),
      );
  }

  watchAuditSummary(
    query: StockAdjustmentAuditQuery,
  ): Observable<StockAdjustmentAuditSummary> {
    const { whereSql, parameters } = buildAuditWhere(query);

    const summarySql = `
      SELECT
        COUNT(*) AS total_count,
        u.id AS unit_id,
        u.name AS unit_name,
        u.code AS unit_code,
        printf('%.2f', COALESCE(SUM(CASE WHEN m.type IN ('STOCK_IN', 'ADJUSTMENT_IN') THEN CAST(m.quantity AS REAL) ELSE 0 END), 0)) AS quantity_in,
        printf('%.2f', COALESCE(SUM(CASE WHEN m.type = 'ADJUSTMENT_OUT' THEN CAST(m.quantity AS REAL) ELSE 0 END), 0)) AS quantity_out,
        printf('%.2f', COALESCE(SUM(CASE WHEN m.type IN ('STOCK_IN', 'ADJUSTMENT_IN') AND CAST(m.value_change AS REAL) > 0 THEN CAST(m.value_change AS REAL) ELSE 0 END), 0)) AS val_in,
        printf('%.2f', COALESCE(SUM(CASE WHEN (m.type = 'ADJUSTMENT_OUT' OR m.reason IN ('DAMAGE', 'LOSS')) AND CAST(m.value_change AS REAL) < 0 THEN ABS(CAST(m.value_change AS REAL)) ELSE 0 END), 0)) AS val_write_off,
        COALESCE(SUM(CASE WHEN m.type = 'ADJUSTMENT_OUT' OR m.reason IN ('DAMAGE', 'LOSS') THEN 1 ELSE 0 END), 0) AS write_off_count,
        COALESCE(SUM(CASE WHEN m.type IN ('STOCK_IN', 'ADJUSTMENT_IN') THEN 1 ELSE 0 END), 0) AS addition_count
      ${FROM_SQL}
      WHERE ${whereSql}
      GROUP BY u.id
    `;

    return this.database.watch(summarySql, parameters).pipe(
      map((rows) => {
        let totalCount = 0;
        let writeOffCount = 0;
        let additionCount = 0;
        let totalWriteOffVal = 0;
        let totalAdditionVal = 0;
        const quantitiesByUnit: UnitQuantitySummary[] = [];

        for (const r of rows) {
          totalCount += Number(r["total_count"] ?? 0);
          writeOffCount += Number(r["write_off_count"] ?? 0);
          additionCount += Number(r["addition_count"] ?? 0);
          totalWriteOffVal += Number(r["val_write_off"] ?? 0);
          totalAdditionVal += Number(r["val_in"] ?? 0);

          const qIn = Number(r["quantity_in"] ?? 0);
          const qOut = Number(r["quantity_out"] ?? 0);
          quantitiesByUnit.push({
            unitId: String(r["unit_id"]),
            unitName: String(r["unit_name"]),
            unitCode: String(r["unit_code"]),
            quantityIn: qIn.toFixed(2),
            quantityOut: qOut.toFixed(2),
            netQuantity: (qIn - qOut).toFixed(2),
          });
        }

        const netVal = totalAdditionVal - totalWriteOffVal;

        return {
          totalCount,
          writeOffCount,
          totalWriteOffAmount: totalWriteOffVal.toFixed(2),
          additionCount,
          totalAdditionAmount: totalAdditionVal.toFixed(2),
          netAdjustedAmount: netVal.toFixed(2),
          quantitiesByUnit,
        };
      }),
    );
  }
}
