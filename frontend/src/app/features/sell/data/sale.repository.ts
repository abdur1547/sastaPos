import { Injectable, inject } from "@angular/core";

import {
  DatabaseExecutor,
  DatabaseService,
} from "../../../core/database/database.service";
import { StoreRepository } from "../../store/store.repository";
import {
  PricedLine,
  SaleTotals,
  computeTotals,
  // requireStock,
  validateAgainstClient,
} from "../domain/sale-calculator";
import { fromScaled, toScaled } from "../domain/decimal";
import { SaleReceipt, SaleRequest } from "../models/sale.model";
import {
  SaleConflictError,
  SaleNotFoundError,
  SaleValidationError,
} from "../sell.errors";
import { SellCatalogRepository } from "./sell-catalog.repository";

export interface SaleContext {
  readonly storeId: string;
  readonly userId: string;
}

const DEFAULT_CURRENCY = "PKR";

/** Write side of the sell screen. Every sale mutation runs in a single local transaction. */
@Injectable({ providedIn: "root" })
export class SaleRepository {
  private readonly database = inject(DatabaseService);
  private readonly catalog = inject(SellCatalogRepository);
  private readonly stores = inject(StoreRepository);

  /** Creates/replaces a draft or completes a sale (use cases 5 and 5a). */
  async submit(request: SaleRequest, context: SaleContext): Promise<SaleReceipt> {
    try {
      return await this.database.writeTransaction((tx) =>
        this.submitInTransaction(tx, request, context),
      );
    } catch (error) {
      console.error("[SaleRepository] submit failed:", error);
      throw error;
    }
  }

  /** The backend has no hard delete, so a discarded draft is voided (use case 5b). */
  async discardDraft(
    saleId: string,
    context: SaleContext,
    reason = "Draft discarded",
  ): Promise<void> {
    try {
      await this.database.writeTransaction(async (tx) => {
        const sale = await tx.getOptional<{ status: string }>(
          "SELECT status FROM sales WHERE id = ? AND store_id = ?",
          [saleId, context.storeId],
        );
        if (!sale) {
          throw new SaleNotFoundError("Pending bill was not found.");
        }
        if (sale.status !== "IN_PROGRESS") {
          throw new SaleConflictError("Only pending bills can be discarded.");
        }
        const now = new Date().toISOString();
        await tx.execute(
          `UPDATE sales SET status = 'VOIDED', void_reason = ?, voided_at = ?,
           voided_by = ?, last_updated = ? WHERE id = ?`,
          [reason, now, context.userId, now, saleId],
        );
      });
    } catch (error) {
      console.error("[SaleRepository] discardDraft failed:", error);
      throw error;
    }
  }

  private async submitInTransaction(
    tx: DatabaseExecutor,
    request: SaleRequest,
    context: SaleContext,
  ): Promise<SaleReceipt> {
    const completing = request.saleStatus === "COMPLETED";
    const now = new Date().toISOString();

    if (request.saleId) {
      const existing = await tx.getOptional<{ status: string }>(
        "SELECT status FROM sales WHERE id = ? AND store_id = ?",
        [request.saleId, context.storeId],
      );
      if (!existing) {
        throw new SaleNotFoundError("Pending bill was not found.");
      }
      if (existing.status !== "IN_PROGRESS") {
        throw new SaleConflictError(
          "Only pending bills can be edited or finalised.",
        );
      }
    }

    const customer = await this.loadCustomer(tx, request, context);
    const products = await this.catalog.findProductsByIds(
      tx,
      request.saleItems.map((item) => item.productId),
      context.storeId,
    );
    const byId = new Map(products.map((product) => [product.id, product]));
    for (const item of request.saleItems) {
      const product = byId.get(item.productId);
      if (!product) {
        throw new SaleNotFoundError(`Product ${item.productId} was not found.`);
      }
      const row = await tx.get<{ status: string }>(
        "SELECT status FROM products WHERE id = ?",
        [product.id],
      );
      if (row.status !== "ACTIVE") {
        throw new SaleValidationError(
          `Product '${product.name}' is not active.`,
        );
      }
    }

    const totals = computeTotals(request, byId);
    validateAgainstClient(request, totals, completing);
    // [DEFERRED_BETA_RETAIL] Stock tracking bypassed for retail beta (never block sales)
    // if (completing) {
    //   requireStock(totals.lines);
    // }

    const saleId = request.saleId ?? globalThis.crypto.randomUUID();
    const invoiceNumber = completing
      ? await this.nextInvoiceNumber(tx, context.storeId, now)
      : await this.draftInvoiceNumber(tx, request.saleId);
    const paid = toScaled(totals.paid, 2);
    const remaining = toScaled(totals.total, 2) - paid;

    await this.writeSale(tx, {
      saleId,
      request,
      totals,
      invoiceNumber,
      remaining: fromScaled(remaining, 2),
      now,
      context,
    });
    await this.writeItems(tx, saleId, totals.lines, now, completing);
    await this.writePayments(tx, saleId, request, now);

    if (completing && customer) {
      await this.writeLedger(tx, {
        saleId,
        customerId: customer.id,
        invoiceNumber,
        totals,
        request,
        remaining,
        balance: customer.account_balance ?? "0",
        now,
      });
    }
    if (completing) {
      await this.writeFiscalReportingIntent(tx, {
        saleId,
        invoiceNumber,
        totals,
        lines: totals.lines,
        request,
        remaining,
        now,
        context,
        customer,
      });
      await tx.execute("INSERT INTO receipt_commits (sale_id) VALUES (?)", [
        saleId,
      ]);
    }

    return {
      id: saleId,
      invoiceNumber,
      status: completing ? "COMPLETED" : "IN_PROGRESS",
      totalAmount: totals.total,
      totalPaid: totals.paid,
      remaining: fromScaled(remaining, 2),
    };
  }

  private async loadCustomer(
    tx: DatabaseExecutor,
    request: SaleRequest,
    context: SaleContext,
  ): Promise<{ id: string; account_balance: string | null } | null> {
    if (!request.customerId) {
      return null;
    }
    const customer = await tx.getOptional<{
      id: string;
      status: string;
      account_balance: string | null;
    }>(
      "SELECT id, status, account_balance FROM customers WHERE id = ? AND store_id = ?",
      [request.customerId, context.storeId],
    );
    if (!customer) {
      throw new SaleNotFoundError("Customer was not found.");
    }
    if (customer.status !== "ACTIVE") {
      throw new SaleValidationError("Customer is not active.");
    }
    return customer;
  }

  private async nextInvoiceNumber(
    tx: DatabaseExecutor,
    storeId: string,
    now: string,
  ): Promise<string> {
    const settings = await this.stores.findSettings(storeId, tx);
    if (!settings) {
      throw new SaleConflictError(
        "Store settings have not synced yet, so an invoice number cannot be issued.",
      );
    }
    const next = settings.nextInvoiceNumber;
    if (
      !Number.isInteger(next) ||
      !Number.isInteger(settings.invoiceNumberStart) ||
      settings.invoiceNumberStart < 1 ||
      next < settings.invoiceNumberStart ||
      next >= 2_147_483_647
    ) {
      throw new SaleConflictError(
        "Store invoice numbering is invalid or exhausted. Update the store settings before completing a sale.",
      );
    }
    await tx.execute(
      "UPDATE business_settings SET next_invoice_number = ?, last_updated = ? WHERE id = ?",
      [next + 1, now, settings.id],
    );
    return `${settings.invoicePrefix}${next}`;
  }

  private async draftInvoiceNumber(
    tx: DatabaseExecutor,
    saleId: string | null,
  ): Promise<string> {
    if (saleId) {
      const existing = await tx.getOptional<{ invoice_number: string }>(
        "SELECT invoice_number FROM sales WHERE id = ?",
        [saleId],
      );
      if (existing?.invoice_number.startsWith("DRAFT-")) {
        return existing.invoice_number;
      }
    }
    return `DRAFT-${globalThis.crypto.randomUUID().slice(0, 8).toUpperCase()}`;
  }

  private async writeSale(
    tx: DatabaseExecutor,
    input: {
      saleId: string;
      request: SaleRequest;
      totals: SaleTotals;
      invoiceNumber: string;
      remaining: string;
      now: string;
      context: SaleContext;
    },
  ): Promise<void> {
    const { saleId, request, totals, invoiceNumber, remaining, now, context } =
      input;
    const status = request.saleStatus;
    if (request.saleId) {
      await tx.execute("DELETE FROM sale_items WHERE sale_id = ?", [saleId]);
      await tx.execute("DELETE FROM payments WHERE sale_id = ?", [saleId]);
      await tx.execute(
        `UPDATE sales SET invoice_number = ?, sale_type = ?, subtotal = ?, discount_amount = ?,
           taxable_amount = ?, tax_amount = ?, total_amount = ?, sold_at = ?, status = ?,
           total_paid = ?, remaining = ?, description = ?, customer_id = ?, user_id = ?,
           last_updated = ? WHERE id = ?`,
        [
          invoiceNumber,
          request.saleType,
          totals.subtotal,
          totals.discount,
          totals.taxable,
          totals.tax,
          totals.total,
          now,
          status,
          totals.paid,
          remaining,
          request.description,
          request.customerId,
          context.userId,
          now,
          saleId,
        ],
      );
      return;
    }
    await tx.execute(
      `INSERT INTO sales (id, invoice_number, sale_type, subtotal, discount_amount, taxable_amount,
         tax_amount, total_amount, currency_code, sold_at, status, total_paid, remaining, description,
         customer_id, user_id, store_id, date_created, last_updated,
         further_tax_amount, extra_tax_amount, fed_amount, sales_tax_withheld_amount,
         income_tax_withheld_amount, tax_pricing_mode,
         customer_registration_status_snapshot, store_registration_status_snapshot)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
         '0.00', '0.00', '0.00', '0.00', '0.00', 'TAX_INCLUSIVE', 'UNREGISTERED', 'UNREGISTERED')`,
      [
        saleId,
        invoiceNumber,
        request.saleType,
        totals.subtotal,
        totals.discount,
        totals.taxable,
        totals.tax,
        totals.total,
        DEFAULT_CURRENCY,
        now,
        status,
        totals.paid,
        remaining,
        request.description,
        request.customerId,
        context.userId,
        context.storeId,
        now,
        now,
      ],
    );
  }

  private async writeItems(
    tx: DatabaseExecutor,
    saleId: string,
    lines: readonly PricedLine[],
    now: string,
    completing: boolean,
  ): Promise<void> {
    for (const line of lines) {
      const itemId = globalThis.crypto.randomUUID();
      const taxAmount = (Number(line.lineTotal) - Number(line.taxable)).toFixed(
        2,
      );
      await tx.execute(
        `INSERT INTO sale_items (id, product_name, sku, quantity, unit_price, tax_rate,
           taxable_amount, line_total, tax_mode, tax_basis, tax_base, discount_amount,
           sales_tax_rate, sales_tax_amount, further_tax_rate, further_tax_amount,
           extra_tax_rate, extra_tax_amount, fed_rate, fed_amount,
           sales_tax_withheld_rate, sales_tax_withheld_amount,
           income_tax_withheld_rate, income_tax_withheld_amount,
           total_tax_amount, tax_classification,
           sale_id, product_id, date_created, last_updated)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'INCLUSIVE', 'TRANSACTION_VALUE', ?, '0.00',
           ?, ?, '0.0000', '0.00', '0.0000', '0.00', '0.0000', '0.00',
           '0.0000', '0.00', '0.0000', '0.00', ?, 'STANDARD_RATED',
           ?, ?, ?, ?)`,
        [
          itemId,
          line.product.name,
          line.product.sku,
          line.quantity,
          line.unitPrice,
          line.taxRate,
          line.taxable,
          line.lineTotal,
          line.taxable,
          line.taxRate,
          taxAmount,
          taxAmount,
          saleId,
          line.product.id,
          now,
          now,
        ],
      );
      if (!completing) {
        continue;
      }
      // [DEFERRED_BETA_RETAIL] Stock movements and stock decrements deferred for beta retail
      /*
      const before = toScaled(line.product.stockQuantity, 2);
      const sold = toScaled(line.quantity, 2);
      const after = fromScaled(before - sold, 2);
      await tx.execute(
        `INSERT INTO stock_movements (id, type, quantity, quantity_before, quantity_after,
           description, product_id, sale_id, sale_item_id, store_id, cost_status, occurred_at, date_created, last_updated)
         VALUES (?, 'SALE', ?, ?, ?, ?, ?, ?, ?, ?, 'UNKNOWN', ?, ?, ?)`,
        [
          globalThis.crypto.randomUUID(),
          line.quantity,
          fromScaled(before, 2),
          after,
          `Sale ${stock.invoiceNumber}`,
          line.product.id,
          saleId,
          itemId,
          stock.storeId,
          now,
          now,
          now,
        ],
      );
      await tx.execute(
        "UPDATE products SET stock_quantity = ?, last_updated = ? WHERE id = ?",
        [after, now, line.product.id],
      );
      */
    }
  }

  private async writePayments(
    tx: DatabaseExecutor,
    saleId: string,
    request: SaleRequest,
    now: string,
  ): Promise<void> {
    for (const payment of request.payments) {
      await tx.execute(
        `INSERT INTO payments (id, amount, method, reference_number, description, sale_id,
           date_created, last_updated) VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
        [
          globalThis.crypto.randomUUID(),
          fromScaled(toScaled(payment.amount, 2), 2),
          payment.method,
          payment.referenceNumber,
          payment.description,
          saleId,
          now,
          now,
        ],
      );
    }
  }

  private async writeLedger(
    tx: DatabaseExecutor,
    input: {
      saleId: string;
      customerId: string;
      invoiceNumber: string;
      totals: SaleTotals;
      request: SaleRequest;
      remaining: bigint;
      balance: string;
      now: string;
    },
  ): Promise<void> {
    const { saleId, customerId, invoiceNumber, totals, request, now } = input;
    const insert = (
      direction: string,
      amount: string,
      type: string,
      description: string | null,
    ) =>
      tx.execute(
        `INSERT INTO ledger_entries (id, direction, amount, type, reference_number, description,
           voided, customer_id, sale_id, date_created, last_updated)
         VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?)`,
        [
          globalThis.crypto.randomUUID(),
          direction,
          amount,
          type,
          invoiceNumber,
          description,
          customerId,
          saleId,
          now,
          now,
        ],
      );

    await insert("DEBIT", totals.total, "SALE", `Sale ${invoiceNumber}`);
    for (const payment of request.payments) {
      await insert(
        "CREDIT",
        fromScaled(toScaled(payment.amount, 2), 2),
        "PAYMENT",
        payment.description ?? `Payment for sale ${invoiceNumber}`,
      );
    }
    const balance = toScaled(input.balance, 2) + input.remaining;
    await tx.execute(
      "UPDATE customers SET account_balance = ?, last_updated = ? WHERE id = ?",
      [fromScaled(balance, 2), now, customerId],
    );
  }

  private async writeFiscalReportingIntent(
    tx: DatabaseExecutor,
    input: {
      saleId: string;
      invoiceNumber: string;
      totals: SaleTotals;
      lines: readonly PricedLine[];
      request: SaleRequest;
      remaining: bigint;
      now: string;
      context: SaleContext;
      customer: { id: string; account_balance: string | null } | null;
    },
  ): Promise<void> {
    const {
      saleId,
      invoiceNumber,
      totals,
      lines,
      remaining,
      now,
      context,
      customer,
    } = input;

    // Load store details for tax configuration snapshot
    const store = await tx.getOptional<{
      id: string;
      name?: string;
      ntn?: string | null;
      strn?: string | null;
      sales_tax_registration_status?: string | null;
      taxpayer_category?: string | null;
      seller_province_code?: string | null;
      currency_code?: string;
      address?: string | null;
      timezone?: string | null;
      fbr_registered?: number | null;
      fbr_reporting_enabled?: number | null;
      fbr_environment?: string | null;
    }>(
      `SELECT id, name, ntn, strn, sales_tax_registration_status, taxpayer_category,
              seller_province_code, currency_code, address, timezone,
              fbr_registered, fbr_reporting_enabled, fbr_environment
       FROM stores WHERE id = ?`,
      [context.storeId],
    );

    const posInfo = await tx.getOptional<{ pos_id: string }>(
      "SELECT pos_id FROM pos_info LIMIT 1",
      [],
    );
    const terminalId = posInfo?.pos_id ?? "DESKTOP-TERMINAL-1";

    let fullCustomer: {
      name: string;
      ntn: string | null;
      cnic: string | null;
      strn: string | null;
      sales_tax_registration_status: string | null;
      province_code: string | null;
      address: string | null;
    } | null = null;

    if (customer?.id) {
      fullCustomer = await tx.getOptional(
        `SELECT name, ntn, cnic, strn, sales_tax_registration_status, province_code, address
         FROM customers WHERE id = ?`,
        [customer.id],
      );
    }

    const gate = fiscalReportingGate(store);
    const sellerProvince = store?.seller_province_code ?? "PB";
    const fiscal = await loadProductFiscalDetails(
      tx,
      lines.map((line) => line.product.id),
    );
    const discounts = allocateDiscount(lines, totals.discount);

    const sourceSnapshot = {
      invoiceNumber,
      invoiceDate: localInvoiceDate(now, store?.timezone),
      soldAt: now,
      currency: store?.currency_code ?? DEFAULT_CURRENCY,
      seller: {
        name: store?.name ?? null,
        ntn: store?.ntn || null,
        strn: store?.strn ?? null,
        province: sellerProvince,
        address: store?.address ?? null,
      },
      buyer: {
        name: fullCustomer?.name ?? "Walk-in Customer",
        ntnCnic: fullCustomer?.ntn || fullCustomer?.cnic || null,
        strn: fullCustomer?.strn ?? null,
        registrationType:
          fullCustomer?.sales_tax_registration_status ?? "UNREGISTERED",
        // A walk-in buyer is at the counter, i.e. in the store's own province.
        province: fullCustomer?.province_code ?? sellerProvince,
        address: fullCustomer?.address ?? null,
      },
      items: lines.map((line, index) => {
        const details = fiscal.get(line.product.id);
        const taxClassification =
          details?.tax_classification ?? "STANDARD_RATED";
        return {
          productId: line.product.id,
          productName: line.product.name,
          sku: line.product.sku,
          pctCode: line.product.pctCode ?? null,
          quantity: line.quantity,
          uom: line.product.unitName || null,
          uoM: details?.fbr_uom_description || null,
          unitPrice: line.unitPrice,
          taxRate: line.taxRate,
          salesTaxRate: line.taxRate,
          taxableAmount: line.taxable,
          salesTaxAmount: line.tax,
          furtherTaxAmount: "0.00",
          extraTaxAmount: "0.00",
          discountAmount: discounts[index],
          taxClassification,
          sroScheduleNo: details?.sro_schedule_no || null,
          // Printed retail price only matters for 3rd Schedule goods, taxed on that price.
          retailPrice:
            taxClassification === "THIRD_SCHEDULE" && details?.retail_price
              ? multiplyMoney(details.retail_price, line.quantity)
              : null,
          lineTotal: line.lineTotal,
        };
      }),
      totals: {
        subtotal: totals.subtotal,
        discount: totals.discount,
        taxable: totals.taxable,
        tax: totals.tax,
        total: totals.total,
        paid: totals.paid,
        remaining: fromScaled(remaining, 2),
      },
    };

    const sourceSnapshotJson = JSON.stringify(sourceSnapshot);
    const sourceHash = await computeSha256Hex(sourceSnapshotJson);

    const postingConfig = {
      storeRegistrationStatus:
        store?.sales_tax_registration_status ?? "UNREGISTERED",
      fbrRegistered: gate.registered,
      strn: store?.strn ?? null,
      sellerProvince,
      taxpayerCategory: store?.taxpayer_category ?? "INDIVIDUAL",
      taxPricingMode: "TAX_INCLUSIVE",
      environment: gate.environment,
      reportingEnabled: gate.reportingEnabled,
    };
    const postingConfigJson = JSON.stringify(postingConfig);

    const intentId = globalThis.crypto.randomUUID();
    const businessOperationId = globalThis.crypto.randomUUID();

    await tx.execute(
      `INSERT INTO fbr_reporting_intents (
         id, store_id, source_kind, sale_id, purchase_id, return_id,
         origin_terminal_id, original_actor_id, business_operation_id,
         source_snapshot_json, source_hash, snapshot_schema_version,
         posting_config_json, posting_config_version, posting_dispatch_generation,
         eligibility_proposal, eligibility_reason, environment, taxpayer_identity,
         created_at, reporting_enabled
       ) VALUES (?, ?, 'SALE', ?, NULL, NULL, ?, ?, ?, ?, ?, ${FISCAL_SNAPSHOT_SCHEMA_VERSION}, ?, 1, 1, ?, ?, ?, ?, ?, ?)`,
      [
        intentId,
        context.storeId,
        saleId,
        terminalId,
        context.userId,
        businessOperationId,
        sourceSnapshotJson,
        sourceHash,
        postingConfigJson,
        gate.eligibilityProposal,
        gate.eligibilityReason,
        gate.environment,
        store?.ntn || null,
        now,
        gate.reportingEnabled ? 1 : 0,
      ],
    );
  }
}

/** Version 2 adds per-line tax amount, FBR unit, discount share and tax treatment. */
const FISCAL_SNAPSHOT_SCHEMA_VERSION = 2;

const PAKISTAN_TIMEZONE = "Asia/Karachi";

export interface FiscalReportingGate {
  readonly registered: boolean;
  readonly reportingEnabled: boolean;
  readonly environment: "SANDBOX" | "PRODUCTION";
  readonly eligibilityProposal: "REPORTABLE" | "REPORTING_OFF" | "NOT_REGISTERED";
  readonly eligibilityReason: string;
}

/**
 * Whether this sale is reported to FBR, frozen at checkout: the store must be registered with FBR
 * (activation completed) and the owner must not have paused live reporting. Every completed sale
 * still gets a reporting record; only those with reportingEnabled are ever sent.
 */
export function fiscalReportingGate(
  store: {
    fbr_registered?: number | null;
    fbr_reporting_enabled?: number | null;
    fbr_environment?: string | null;
  } | null,
): FiscalReportingGate {
  const registered = Number(store?.fbr_registered ?? 0) === 1;
  const reportingEnabled =
    registered && Number(store?.fbr_reporting_enabled ?? 0) === 1;
  const environment =
    store?.fbr_environment === "PRODUCTION" ? "PRODUCTION" : "SANDBOX";
  if (!registered) {
    return {
      registered,
      reportingEnabled,
      environment,
      eligibilityProposal: "NOT_REGISTERED",
      eligibilityReason: "Store is not registered with FBR",
    };
  }
  if (!reportingEnabled) {
    return {
      registered,
      reportingEnabled,
      environment,
      eligibilityProposal: "REPORTING_OFF",
      eligibilityReason: "FBR reporting was paused when this sale was made",
    };
  }
  return {
    registered,
    reportingEnabled,
    environment,
    eligibilityProposal: "REPORTABLE",
    eligibilityReason: "Store is registered with FBR and reporting is on",
  };
}

/** Invoice date (YYYY-MM-DD) of a UTC instant in the store's timezone, Pakistan by default. */
export function localInvoiceDate(
  isoInstant: string,
  timezone?: string | null,
): string {
  const instant = new Date(isoInstant);
  const format = (timeZone: string) =>
    new Intl.DateTimeFormat("en-CA", {
      timeZone,
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
    }).format(instant);
  try {
    return format(timezone || PAKISTAN_TIMEZONE);
  } catch {
    return format(PAKISTAN_TIMEZONE);
  }
}

/**
 * Splits the invoice-level discount across lines in proportion to their taxable value, so FBR
 * line values add up to the invoice. Rounding remainder goes to the last line.
 */
export function allocateDiscount(
  lines: readonly { readonly taxable: string }[],
  discount: string,
): string[] {
  const total = toScaled(discount, 2);
  if (lines.length === 0) {
    return [];
  }
  const bases = lines.map((line) => toScaled(line.taxable, 2));
  const baseSum = bases.reduce((sum, base) => sum + base, 0n);
  if (total <= 0n || baseSum <= 0n) {
    return lines.map(() => "0.00");
  }
  let allocated = 0n;
  return bases.map((base, index) => {
    const share =
      index === bases.length - 1 ? total - allocated : (total * base) / baseSum;
    allocated += share;
    return fromScaled(share, 2);
  });
}

function multiplyMoney(price: string, quantity: string): string {
  return fromScaled(
    (toScaled(price, 2) * toScaled(quantity, 2) + 50n) / 100n,
    2,
  );
}

interface ProductFiscalDetails {
  readonly id: string;
  readonly tax_classification: string | null;
  readonly retail_price: string | null;
  readonly sro_schedule_no: string | null;
  readonly fbr_uom_description: string | null;
  [key: string]: string | null;
}

async function loadProductFiscalDetails(
  tx: DatabaseExecutor,
  productIds: readonly string[],
): Promise<Map<string, ProductFiscalDetails>> {
  const ids = [...new Set(productIds)];
  if (ids.length === 0) {
    return new Map();
  }
  const rows =
    (await tx.getAll<ProductFiscalDetails>(
      `SELECT p.id, p.tax_classification, p.retail_price, p.sro_schedule_no,
              u.fbr_uom_description
       FROM products p
       LEFT JOIN units_of_measures u ON u.id = p.units_of_measure_id
       WHERE p.id IN (${ids.map(() => "?").join(", ")})`,
      ids,
    )) ?? [];
  return new Map(rows.map((row) => [row.id, row]));
}

async function computeSha256Hex(content: string): Promise<string> {
  if (typeof globalThis.crypto?.subtle?.digest === "function") {
    const data = new TextEncoder().encode(content);
    const digest = await globalThis.crypto.subtle.digest("SHA-256", data);
    return Array.from(new Uint8Array(digest))
      .map((b) => b.toString(16).padStart(2, "0"))
      .join("");
  }
  try {
    const globalReq = (
      globalThis as {
        require?: (mod: string) => {
          createHash?: (alg: string) => {
            update: (
              d: string,
              enc: string,
            ) => { digest: (fmt: string) => string };
          };
        };
      }
    ).require;
    if (typeof globalReq === "function") {
      const nodeCrypto = globalReq("crypto");
      if (nodeCrypto && typeof nodeCrypto.createHash === "function") {
        return nodeCrypto
          .createHash("sha256")
          .update(content, "utf8")
          .digest("hex");
      }
    }
  } catch {
    // fallback
  }
  let h1 = 0xdeadbeef,
    h2 = 0x41c6ce57;
  for (let i = 0; i < content.length; i++) {
    const ch = content.charCodeAt(i);
    h1 = Math.imul(h1 ^ ch, 2654435761);
    h2 = Math.imul(h2 ^ ch, 1597334677);
  }
  const hex =
    (h1 >>> 0).toString(16).padStart(8, "0") +
    (h2 >>> 0).toString(16).padStart(8, "0");
  return hex.repeat(4);
}
