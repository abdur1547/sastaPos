import { SqliteRecord, SqliteValue } from "@powersync/common";

import {
  CostStatus,
  StockMovementItem,
  StockMovementReason,
  StockMovementType,
} from "../models/inventory.model";

export function parseSqlTimestamp(
  value: string | null | undefined,
): Date | null {
  if (!value) return null;
  const text = value.trim().replace(" ", "T");
  const zoned = /([zZ]|[+-]\d{2}:?\d{2})$/.test(text) ? text : `${text}Z`;
  const date = new Date(zoned);
  return Number.isNaN(date.getTime()) ? null : date;
}

export function toSqliteUtc(date: Date): string {
  return date.toISOString().slice(0, 19).replace("T", " ");
}

export function requiredText(
  value: SqliteValue | undefined,
  column: string,
): string {
  if (typeof value !== "string" || value === "") {
    throw new Error(`Missing ${column} in local inventory data.`);
  }
  return value;
}

export function nullableText(value: SqliteValue | undefined): string | null {
  if (value === null || value === undefined || value === "") return null;
  return String(value);
}

export function requiredDecimal(
  value: SqliteValue | undefined,
  fallback: string = "0.00",
): string {
  if (value === null || value === undefined || value === "") return fallback;
  if (typeof value === "number") return value.toFixed(2);
  const text = String(value).trim();
  const num = Number(text);
  return Number.isNaN(num) ? fallback : num.toFixed(2);
}

export function resolveMovementLabel(
  type: StockMovementType,
  reversalOfId: string | null,
  reason: StockMovementReason | null,
): string {
  const isReversal = Boolean(reversalOfId);
  switch (type) {
    case "SALE":
      return "Sale";
    case "PURCHASE":
      return "Purchase";
    case "SALE_RETURN":
      return isReversal ? "Sale void reversal" : "Sale return";
    case "PURCHASE_RETURN":
      return isReversal ? "Purchase void reversal" : "Purchase return";
    case "ADJUSTMENT_IN":
      if (reason === "RESTOCK") return "Restock";
      if (reason === "OPENING_STOCK") return "Opening stock";
      if (reason === "STOCKTAKE") return "Stocktake (+)";
      return "Adjustment in";
    case "ADJUSTMENT_OUT":
      if (reason === "DAMAGE") return "Damage write-off";
      if (reason === "LOSS") return "Loss write-off";
      if (reason === "STOCKTAKE") return "Stocktake (-)";
      return "Adjustment out";
    case "STOCK_IN":
      return "Opening stock";
    default:
      return type;
  }
}

export function isInDirection(type: StockMovementType): boolean {
  return (
    type === "PURCHASE" ||
    type === "SALE_RETURN" ||
    type === "ADJUSTMENT_IN" ||
    type === "STOCK_IN"
  );
}

export function mapStockMovementRow(row: SqliteRecord): StockMovementItem {
  const type = (row["type"] as StockMovementType) ?? "ADJUSTMENT_IN";
  const isIn = isInDirection(type);
  const reversalOfId = nullableText(row["reversal_of_movement_id"]);
  const reason = nullableText(row["reason"]) as StockMovementReason | null;
  const label = resolveMovementLabel(type, reversalOfId, reason);

  const rawOccurred = (row["occurred_at"] ?? row["date_created"]) as string;
  const occurredAt = parseSqlTimestamp(rawOccurred) ?? new Date();

  const quantity = requiredDecimal(row["quantity"]);
  const quantityBefore = requiredDecimal(row["quantity_before"]);
  const quantityAfter = requiredDecimal(row["quantity_after"]);

  const costStatus = ((row["cost_status"] as string) ??
    "UNKNOWN") as CostStatus;
  const rawUnitCost = nullableText(row["unit_cost"]);
  const unitCost = rawUnitCost !== null ? Number(rawUnitCost).toFixed(4) : null;
  const valueChange = nullableText(row["value_change"]);
  const inventoryValueBefore = nullableText(row["inventory_value_before"]);
  const inventoryValueAfter = nullableText(row["inventory_value_after"]);
  const averageCostBefore = nullableText(row["average_cost_before"]);
  const averageCostAfter = nullableText(row["average_cost_after"]);

  let sourceType: "SALE" | "PURCHASE" | "RETURN" | "MANUAL" = "MANUAL";
  if (row["sale_id"]) {
    sourceType = "SALE";
  } else if (row["purchase_id"]) {
    sourceType = "PURCHASE";
  } else if (row["return_id"]) {
    sourceType = "RETURN";
  }

  const partyName = nullableText(row["customer_name"] ?? row["vendor_name"]);
  const partyType = row["customer_name"]
    ? "CUSTOMER"
    : row["vendor_name"]
      ? "VENDOR"
      : null;

  return {
    id: requiredText(row["id"], "id"),
    occurredAt,
    type,
    direction: isIn ? "IN" : "OUT",
    movementLabel: label,
    quantity,
    quantityIn: isIn ? quantity : null,
    quantityOut: !isIn ? quantity : null,
    quantityBefore,
    quantityAfter,
    unitCost,
    valueChange,
    inventoryValueBefore,
    inventoryValueAfter,
    averageCostBefore,
    averageCostAfter,
    costStatus,
    description: requiredText(row["description"], "description"),
    reason,
    reversalOfMovementId: reversalOfId,
    isReversal: Boolean(reversalOfId),
    productId: requiredText(row["product_id"], "product_id"),
    productName: requiredText(row["product_name"], "product_name"),
    productSku: nullableText(row["product_sku"]),
    productBarcode: nullableText(row["product_barcode"]),
    productPctCode: requiredText(row["product_pct_code"], "product_pct_code"),
    unitName: requiredText(row["unit_name"], "unit_name"),
    unitCode: requiredText(row["unit_code"], "unit_code"),
    allowsFraction: Boolean(row["allows_fraction"]),
    sourceType,
    sourceInvoiceNumber: nullableText(row["sale_invoice_number"]),
    partyName,
    partyType,
    staffName: nullableText(row["user_name"]),
    syncStatus: "SYNCED",
  };
}
