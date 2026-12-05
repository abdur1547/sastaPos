import { Injectable, inject } from "@angular/core";
import { SqliteRecord, SqliteValue } from "@powersync/common";
import { Observable, map } from "rxjs";

import {
  DatabaseExecutor,
  DatabaseService,
} from "../../core/database/database.service";
import {
  ProductConflictError,
  ProductNotFoundError,
  ProductPersistenceError,
} from "./product.errors";
import {
  DEFAULT_TAX_TREATMENT,
  TaxTreatment,
  isTaxTreatment,
} from "../../shared/tax/tax-treatment";
import { Product, ProductStatus } from "./product.model";
import {
  ProductFilters,
  ProductListItem,
  ProductPage,
  ProductPageRequest,
  ProductSort,
  ProductSortField,
} from "./product-query.model";

export type NewProductRecord = Product;

export interface ProductChanges {
  readonly name?: string;
  readonly sku?: string | null;
  readonly barcode?: string | null;
  readonly pctCode?: string;
  readonly description?: string | null;
  readonly unitPrice?: string;
  readonly status?: ProductStatus;
  readonly unitsOfMeasureId?: string;
  readonly taxClassification?: TaxTreatment;
  readonly retailPrice?: string | null;
  readonly salesTaxRate?: string | null;
  readonly sroScheduleNo?: string | null;
  readonly sroItemSerialNo?: string | null;
}

interface UniqueKeyRow extends SqliteRecord {
  readonly product_id: SqliteValue;
}

const PRODUCT_COLUMNS =
  "id, name, sku, barcode, pct_code, description, unit_price, stock_quantity, status, units_of_measure_id, " +
  "tax_classification, retail_price, sales_tax_rate, sro_schedule_no, sro_item_serial_no, " +
  "store_id, date_created, last_updated";

const SORT_COLUMNS: Record<ProductSortField, string> = {
  name: "p.name COLLATE NOCASE",
  sku: "p.sku COLLATE NOCASE",
  barcode: "p.barcode",
  pctCode: "p.pct_code",
  unitsOfMeasureName: "u.name COLLATE NOCASE",
  unitPrice: "CAST(p.unit_price AS REAL)",
  stockQuantity: "CAST(p.stock_quantity AS REAL)",
  status: "p.status",
  lastUpdated: "p.last_updated",
};

const STOCK_OPERATORS = { LTE: "<=", GTE: ">=", EQ: "=" } as const;

const UPDATE_FIELDS = [
  ["name", "name"],
  ["sku", "sku"],
  ["barcode", "barcode"],
  ["pctCode", "pct_code"],
  ["description", "description"],
  ["unitPrice", "unit_price"],
  ["status", "status"],
  ["unitsOfMeasureId", "units_of_measure_id"],
  ["taxClassification", "tax_classification"],
  ["retailPrice", "retail_price"],
  ["salesTaxRate", "sales_tax_rate"],
  ["sroScheduleNo", "sro_schedule_no"],
  ["sroItemSerialNo", "sro_item_serial_no"],
] as const;

@Injectable({ providedIn: "root" })
export class ProductRepository {
  private readonly database = inject(DatabaseService);

  async create(product: NewProductRecord): Promise<Product> {
    return this.database.writeTransaction(async (transaction) => {
      await this.insertUniqueKeys(
        transaction,
        product.id,
        product.storeId,
        this.uniqueValues(product),
      );
      await transaction.execute(
        `INSERT INTO products (${PRODUCT_COLUMNS}, cost_status) VALUES (${Array.from({ length: 19 }, () => "?").join(", ")})`,
        [
          product.id,
          product.name,
          product.sku,
          product.barcode,
          product.pctCode,
          product.description,
          product.unitPrice,
          product.stockQuantity,
          product.status,
          product.unitsOfMeasureId,
          product.taxClassification,
          product.retailPrice,
          product.salesTaxRate,
          product.sroScheduleNo,
          product.sroItemSerialNo,
          product.storeId,
          product.dateCreated,
          product.lastUpdated,
          "UNKNOWN",
        ],
      );
      if (product.stockQuantity !== "0.00") {
        await this.insertInitialStockMovement(transaction, product);
      }
      return { ...product };
    });
  }

  async findById(id: string, storeId: string): Promise<Product | null> {
    const row = await this.database.getOptional<SqliteRecord>(
      `SELECT ${PRODUCT_COLUMNS} FROM products WHERE id = ? AND store_id = ?`,
      [id, storeId],
    );
    return row ? this.mapProductRow(row) : null;
  }

  list(storeId: string, search = ""): Promise<readonly Product[]> {
    const { sql, parameters } = this.listQuery(storeId, search);
    return this.database
      .getAll<SqliteRecord>(sql, parameters)
      .then((rows) => rows.map((row) => this.mapProductRow(row)));
  }

  watch(storeId: string, search = ""): Observable<readonly Product[]> {
    const { sql, parameters } = this.listQuery(storeId, search);
    return this.database
      .watch(sql, parameters)
      .pipe(map((rows) => rows.map((row) => this.mapProductRow(row))));
  }

  /** Emits a page of products, re-running whenever the underlying tables change. */
  watchPage(
    storeId: string,
    filters: ProductFilters,
    sort: ProductSort,
    request: ProductPageRequest,
  ): Observable<ProductPage> {
    const { whereSql, parameters } = this.filterQuery(storeId, filters);
    const direction = sort.direction === "desc" ? "DESC" : "ASC";
    const orderSql = `${SORT_COLUMNS[sort.field] ?? SORT_COLUMNS.name} ${direction}, p.id`;
    const from = `FROM products p LEFT JOIN units_of_measures u ON u.id = p.units_of_measure_id WHERE ${whereSql}`;
    const offset = request.pageIndex * request.pageSize;
    return this.database
      .watch(
        `SELECT p.${PRODUCT_COLUMNS.split(", ").join(", p.")}, u.name AS units_of_measure_name,
          (SELECT COUNT(*) ${from}) AS total_count
         ${from} ORDER BY ${orderSql} LIMIT ? OFFSET ?`,
        [...parameters, ...parameters, request.pageSize, offset],
      )
      .pipe(map((rows) => this.toPage(rows)));
  }

  async update(
    id: string,
    storeId: string,
    changes: ProductChanges,
  ): Promise<Product> {
    return this.database.writeTransaction(async (transaction) => {
      const row = await this.requireProduct(transaction, id, storeId);
      const previous = this.mapProductRow(row);
      const merged = {
        ...previous,
        ...changes,
        lastUpdated: new Date().toISOString(),
      };
      const keyValues = this.uniqueValues(merged);

      await transaction.execute(
        "DELETE FROM product_unique_keys WHERE product_id = ?",
        [id],
      );
      await this.insertUniqueKeys(transaction, id, storeId, keyValues);

      const assignments: string[] = [];
      const parameters: SqliteValue[] = [];
      for (const [field, column] of UPDATE_FIELDS) {
        const value = changes[field];
        if (value === undefined) {
          continue;
        }
        assignments.push(`${column} = ?`);
        parameters.push(value);
      }
      assignments.push("last_updated = ?");
      parameters.push(merged.lastUpdated, id, storeId);

      await transaction.execute(
        `UPDATE products SET ${assignments.join(", ")} WHERE id = ? AND store_id = ?`,
        parameters,
      );
      return merged;
    });
  }

  async delete(id: string, storeId: string): Promise<void> {
    await this.database.writeTransaction(async (transaction) => {
      await this.requireProduct(transaction, id, storeId);
      await transaction.execute(
        "DELETE FROM stock_movements WHERE product_id = ?",
        [id],
      );
      await transaction.execute(
        "DELETE FROM product_tax_categories WHERE product_id = ?",
        [id],
      );
      await transaction.execute(
        "DELETE FROM product_unique_keys WHERE product_id = ?",
        [id],
      );
      await transaction.execute(
        "DELETE FROM products WHERE id = ? AND store_id = ?",
        [id, storeId],
      );
    });
  }

  private listQuery(
    storeId: string,
    search: string,
  ): { sql: string; parameters: SqliteValue[] } {
    const parameters: SqliteValue[] = [storeId];
    const where = ["p.store_id = ?"];
    const normalizedSearch = search.trim();

    if (normalizedSearch) {
      const pattern = `%${normalizedSearch.replace(/[\\%_]/g, "\\$&")}%`;
      where.push(
        `(p.name LIKE ? ESCAPE '\\' COLLATE NOCASE OR p.sku LIKE ? ESCAPE '\\' COLLATE NOCASE
          OR p.barcode LIKE ? ESCAPE '\\' COLLATE NOCASE OR p.pct_code LIKE ? ESCAPE '\\' COLLATE NOCASE)`,
      );
      parameters.push(pattern, pattern, pattern, pattern);
    }

    return {
      sql: `
        SELECT p.${PRODUCT_COLUMNS.split(", ").join(", p.")}
        FROM products p
        WHERE ${where.join(" AND ")}
        ORDER BY p.name COLLATE NOCASE, p.id
      `,
      parameters,
    };
  }

  private filterQuery(
    storeId: string,
    filters: ProductFilters,
  ): { whereSql: string; parameters: SqliteValue[] } {
    const parameters: SqliteValue[] = [storeId];
    const where = ["p.store_id = ?"];
    const search = filters.search.trim();

    if (search) {
      const pattern = `%${search.replace(/[\\%_]/g, "\\$&")}%`;
      where.push(
        `(${["p.name", "p.description", "p.sku", "p.barcode", "p.pct_code"]
          .map((column) => `${column} LIKE ? ESCAPE '\\' COLLATE NOCASE`)
          .join(" OR ")})`,
      );
      parameters.push(pattern, pattern, pattern, pattern, pattern);
    }
    if (filters.status !== "ALL") {
      where.push("p.status = ?");
      parameters.push(filters.status);
    }
    const stockValue = parseNumber(filters.stockValue);
    if (filters.stockOperator !== "ANY" && stockValue !== null) {
      where.push(
        `CAST(p.stock_quantity AS REAL) ${STOCK_OPERATORS[filters.stockOperator]} ?`,
      );
      parameters.push(stockValue);
    }
    const minPrice = parseNumber(filters.minPrice);
    if (minPrice !== null) {
      where.push("CAST(p.unit_price AS REAL) >= ?");
      parameters.push(minPrice);
    }
    const maxPrice = parseNumber(filters.maxPrice);
    if (maxPrice !== null) {
      where.push("CAST(p.unit_price AS REAL) <= ?");
      parameters.push(maxPrice);
    }
    if (filters.unitsOfMeasureId) {
      where.push("p.units_of_measure_id = ?");
      parameters.push(filters.unitsOfMeasureId);
    }

    return { whereSql: where.join(" AND "), parameters };
  }

  private toPage(rows: readonly SqliteRecord[]): ProductPage {
    const total = rows.length ? Number(rows[0]["total_count"]) : 0;
    const items: ProductListItem[] = rows.map((row) => ({
      ...this.mapProductRow(row),
      unitsOfMeasureName: nullableText(
        row["units_of_measure_name"] ?? null,
        "units_of_measure_name",
      ),
    }));
    return { items, total };
  }

  private async requireProduct(
    transaction: DatabaseExecutor,
    id: string,
    storeId: string,
  ): Promise<SqliteRecord> {
    const row = await transaction.getOptional<SqliteRecord>(
      `SELECT ${PRODUCT_COLUMNS} FROM products WHERE id = ? AND store_id = ?`,
      [id, storeId],
    );
    if (!row) {
      throw new ProductNotFoundError(id);
    }
    return row;
  }

  private async insertUniqueKeys(
    transaction: DatabaseExecutor,
    productId: string,
    storeId: string,
    values: readonly {
      readonly type: "sku" | "barcode" | "pctCode";
      readonly value: string;
    }[],
  ): Promise<void> {
    for (const { type, value } of values) {
      const normalizedValue = value.toLowerCase();
      const id = JSON.stringify([storeId, type, normalizedValue]);
      const existing = await transaction.getOptional<UniqueKeyRow>(
        "SELECT product_id FROM product_unique_keys WHERE id = ?",
        [id],
      );
      if (existing) {
        if (requiredText(existing.product_id, "product_id") !== productId) {
          throw new ProductConflictError(type);
        }
        continue;
      }
      await transaction.execute(
        "INSERT INTO product_unique_keys (id, product_id, store_id, key_type, normalized_value) VALUES (?, ?, ?, ?, ?)",
        [id, productId, storeId, type, normalizedValue],
      );
    }
  }

  private uniqueValues(
    product: Pick<Product, "sku" | "barcode" | "pctCode">,
  ): readonly {
    readonly type: "sku" | "barcode" | "pctCode";
    readonly value: string;
  }[] {
    const values: { type: "sku" | "barcode" | "pctCode"; value: string }[] = [
      { type: "pctCode", value: product.pctCode },
    ];
    if (product.sku !== null) {
      values.push({ type: "sku", value: product.sku });
    }
    if (product.barcode !== null) {
      values.push({ type: "barcode", value: product.barcode });
    }
    return values;
  }

  private mapProductRow(row: SqliteRecord): Product {
    const status = requiredText(row["status"], "status");
    if (status !== "ACTIVE" && status !== "INACTIVE") {
      throw new ProductPersistenceError(
        `Unexpected product status "${status}" in local storage.`,
      );
    }
    return {
      id: requiredText(row["id"], "id"),
      name: requiredText(row["name"], "name"),
      sku: nullableText(row["sku"], "sku"),
      barcode: nullableText(row["barcode"], "barcode"),
      pctCode: requiredText(row["pct_code"], "pct_code"),
      description: nullableText(row["description"], "description"),
      unitPrice: requiredDecimal(row["unit_price"], "unit_price"),
      stockQuantity: requiredDecimal(row["stock_quantity"], "stock_quantity"),
      status,
      unitsOfMeasureId: requiredText(
        row["units_of_measure_id"],
        "units_of_measure_id",
      ),
      // Products synced before Phase 2 may lack a treatment: they are standard-rated.
      taxClassification: isTaxTreatment(row["tax_classification"])
        ? row["tax_classification"]
        : DEFAULT_TAX_TREATMENT,
      retailPrice: nullableText(row["retail_price"] ?? null, "retail_price"),
      salesTaxRate: nullableText(row["sales_tax_rate"] ?? null, "sales_tax_rate"),
      sroScheduleNo: nullableText(
        row["sro_schedule_no"] ?? null,
        "sro_schedule_no",
      ),
      sroItemSerialNo: nullableText(
        row["sro_item_serial_no"] ?? null,
        "sro_item_serial_no",
      ),
      storeId: requiredText(row["store_id"], "store_id"),
      dateCreated: requiredText(row["date_created"], "date_created"),
      lastUpdated: requiredText(row["last_updated"], "last_updated"),
    };
  }

  private async insertInitialStockMovement(
    transaction: DatabaseExecutor,
    product: NewProductRecord,
  ): Promise<void> {
    const id = globalThis.crypto.randomUUID();
    await transaction.execute(
      `INSERT INTO stock_movements (
        id, type, quantity, quantity_before, quantity_after, description,
        product_id, store_id, cost_status, occurred_at, date_created, last_updated
      ) VALUES (?, 'ADJUSTMENT_IN', ?, '0.00', ?, 'Initial stock', ?, ?, 'UNKNOWN', ?, ?, ?)`,
      [
        id,
        product.stockQuantity,
        product.stockQuantity,
        product.id,
        product.storeId,
        product.dateCreated,
        product.dateCreated,
        product.lastUpdated,
      ],
    );
  }
}

function parseNumber(value: string): number | null {
  const parsed = value.trim() === "" ? NaN : Number(value);
  return Number.isFinite(parsed) ? parsed : null;
}

function requiredText(value: SqliteValue, column: string): string {
  if (typeof value !== "string") {
    throw new ProductPersistenceError(
      `Expected text in local product column "${column}".`,
    );
  }
  return value;
}

function nullableText(value: SqliteValue, column: string): string | null {
  return value === null ? null : requiredText(value, column);
}

function requiredDecimal(value: SqliteValue, column: string): string {
  if (typeof value !== "string" || !/^\d{1,16}\.\d{2}$/.test(value)) {
    throw new ProductPersistenceError(
      `Expected a two-decimal string in local product column "${column}".`,
    );
  }
  return value;
}
