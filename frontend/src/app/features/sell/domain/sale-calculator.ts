import { SaleRequest, SalePaymentRequest } from "../models/sale.model";
import { SellProduct } from "../models/sell.model";
import { SaleConflictError, SaleValidationError } from "../sell.errors";
import { divRound, fromScaled, toScaled } from "./decimal";

/** Mirrors `MoneyLimits.MAX_AMOUNT` (numeric(18,2)) on the backend. */
const MAX_AMOUNT = toScaled("9999999999999999.99", 2);
const ZERO = 0n;
/** 100% at scale 4, the scale tax rates are kept at. */
const HUNDRED_PERCENT = 1_000_000n;

/**
 * One priced cart line. Shelf prices include sales tax, so what the customer pays for the line
 * is `gross - discount`; `tax` is the sales tax inside that and `taxable` the value excluding it.
 */
export interface PricedLine {
  readonly product: SellProduct;
  /** Quantity at 2 decimals, e.g. "2.00". */
  readonly quantity: string;
  /** Shelf price per unit, tax included. */
  readonly unitPrice: string;
  /** Sales tax rate in percent at 4 decimals, e.g. "18.0000". */
  readonly taxRate: string;
  /** unitPrice x quantity, tax included. */
  readonly gross: string;
  /** This line's share of the invoice discount. */
  readonly discount: string;
  /** Value excluding sales tax, after discount (FBR "valueSalesExcludingST"). */
  readonly taxable: string;
  readonly tax: string;
  /** What the customer pays for the line: gross - discount = taxable + tax. */
  readonly lineTotal: string;
  /** Printed retail price x quantity for 3rd Schedule goods, otherwise null. */
  readonly retailValue: string | null;
}

export interface SaleTotals {
  readonly lines: readonly PricedLine[];
  /** Sum of the lines' tax-inclusive amounts before discount. */
  readonly subtotal: string;
  readonly discount: string;
  /** Value excluding sales tax, after discount. */
  readonly taxable: string;
  /** Sales tax included in the total. */
  readonly tax: string;
  /** subtotal - discount = taxable + tax. */
  readonly total: string;
  readonly paid: string;
}

export interface QuantifiedProduct {
  readonly product: SellProduct;
  readonly quantity: string | number;
}

/**
 * Sales tax inside a tax-inclusive amount: `amount - round(amount x 100 / (100 + rate))`.
 * Same as the backend's `SaleCalculator.includedTax`.
 */
export function includedTax(amount: bigint, ratePercent: bigint): bigint {
  if (ratePercent <= ZERO) {
    return ZERO;
  }
  return (
    amount - divRound(amount * HUNDRED_PERCENT, HUNDRED_PERCENT + ratePercent)
  );
}

/**
 * Splits the invoice discount across lines in proportion to their amounts, truncated, with the
 * remainder on the last line. Same split as the backend, so FBR line values add up to the invoice.
 */
export function allocateDiscount(
  amounts: readonly bigint[],
  discount: bigint,
): bigint[] {
  const sum = amounts.reduce((total, amount) => total + amount, ZERO);
  if (amounts.length === 0) {
    return [];
  }
  if (discount <= ZERO || sum <= ZERO) {
    return amounts.map(() => ZERO);
  }
  let allocated = ZERO;
  return amounts.map((amount, index) => {
    const share =
      index === amounts.length - 1
        ? discount - allocated
        : (discount * amount) / sum;
    allocated += share;
    return share;
  });
}

interface LineInput {
  readonly product: SellProduct;
  readonly quantity: bigint;
  readonly unitPrice: bigint;
  readonly gross: bigint;
}

function lineInput(product: SellProduct, quantity: string | number): LineInput {
  const qty = toScaled(quantity, 2);
  const unitPrice = toScaled(product.unitPrice, 2);
  return {
    product,
    quantity: qty,
    unitPrice,
    gross: divRound(unitPrice * qty, 100n),
  };
}

/**
 * Prices the lines after the discount is split. `strict` rejects what the backend rejects:
 * a 3rd Schedule product without a printed retail price, or a discount that leaves less than
 * the tax on that printed price.
 */
function priceLines(
  inputs: readonly LineInput[],
  discount: bigint,
  strict: boolean,
): PricedLine[] {
  const shares = allocateDiscount(
    inputs.map((input) => input.gross),
    discount,
  );
  return inputs.map((input, index) => {
    const { product } = input;
    const rate = toScaled(product.taxRate, 4);
    const net = input.gross - shares[index];
    let retailValue: bigint | null = null;
    if (product.taxClassification === "THIRD_SCHEDULE") {
      const retail = product.retailPrice
        ? toScaled(product.retailPrice, 2)
        : ZERO;
      if (retail > ZERO) {
        retailValue = divRound(retail * input.quantity, 100n);
      } else if (strict) {
        throw new SaleValidationError(
          `'${product.name}' is a 3rd Schedule product without a printed retail price. Add it on the product first.`,
        );
      }
    }
    // 3rd Schedule goods are taxed on the printed retail price, even when sold for less.
    const tax = includedTax(retailValue ?? net, rate);
    const taxable = net - tax;
    if (strict && taxable < ZERO) {
      throw new SaleValidationError(
        `Discount on '${product.name}' leaves less than the sales tax on its printed retail price.`,
      );
    }
    return {
      product,
      quantity: fromScaled(input.quantity, 2),
      unitPrice: fromScaled(input.unitPrice, 2),
      taxRate: fromScaled(rate, 4),
      gross: fromScaled(input.gross, 2),
      discount: fromScaled(shares[index], 2),
      taxable: fromScaled(taxable, 2),
      tax: fromScaled(tax, 2),
      lineTotal: fromScaled(net, 2),
      retailValue: retailValue === null ? null : fromScaled(retailValue, 2),
    };
  });
}

function summarize(
  lines: readonly PricedLine[],
  discount: bigint,
  paid: bigint,
): SaleTotals {
  const sum = (pick: (line: PricedLine) => string) =>
    lines.reduce((total, line) => total + toScaled(pick(line), 2), ZERO);
  const subtotal = sum((line) => line.gross);
  return {
    lines,
    subtotal: fromScaled(subtotal, 2),
    discount: fromScaled(discount, 2),
    taxable: fromScaled(
      sum((line) => line.taxable),
      2,
    ),
    tax: fromScaled(
      sum((line) => line.tax),
      2,
    ),
    total: fromScaled(subtotal - discount, 2),
    paid: fromScaled(paid, 2),
  };
}

/**
 * Non-throwing totals for the live cart. Shelf prices include tax: the customer pays
 * subtotal - discount, and the tax shown is the part of that which is sales tax.
 */
export function previewTotals(
  items: readonly QuantifiedProduct[],
  discount: string | number,
): SaleTotals {
  const inputs = items.map((item) => lineInput(item.product, item.quantity));
  const subtotal = inputs.reduce((sum, input) => sum + input.gross, ZERO);
  const requested = toScaled(discount, 2);
  // Clamp so the preview never splits more than the cart is worth.
  const applied =
    requested < ZERO ? ZERO : requested > subtotal ? subtotal : requested;
  return {
    ...summarize(priceLines(inputs, applied, false), applied, ZERO),
    discount: fromScaled(requested, 2),
  };
}

/**
 * Server-equivalent calculation (`SaleCalculator.calculate`, tax-inclusive): validates quantities
 * against the unit of measure, the client-supplied line totals and the discount, then sums payments.
 */
export function computeTotals(
  request: SaleRequest,
  products: ReadonlyMap<string, SellProduct>,
): SaleTotals {
  const inputs: LineInput[] = [];
  for (const item of request.saleItems) {
    const product = products.get(item.productId);
    if (!product) {
      throw new SaleValidationError(`Product ${item.productId} was not found.`);
    }
    const input = lineInput(product, item.quantity);
    if (input.quantity <= ZERO) {
      throw new SaleValidationError(
        `quantity of product '${product.name}' must be greater than zero.`,
      );
    }
    if (!product.allowsFraction && input.quantity % 100n !== ZERO) {
      throw new SaleValidationError(
        `quantity of product '${product.name}' must be a whole number for unit of measure '${product.unitName}'.`,
      );
    }
    if (input.gross > MAX_AMOUNT) {
      throw new SaleValidationError(
        `Line total of product '${product.name}' is too large.`,
      );
    }
    if (input.gross !== toScaled(item.itemTotal, 2)) {
      throw new SaleValidationError(
        `itemTotal of product '${product.name}' must be ${fromScaled(input.gross, 2)} ` +
          `(unitPrice ${product.unitPrice} x quantity ${fromScaled(input.quantity, 2)}) but was ${item.itemTotal}. ` +
          "The product price may have changed.",
      );
    }
    inputs.push(input);
  }

  const subtotal = inputs.reduce((sum, input) => sum + input.gross, ZERO);
  const discount = toScaled(request.discount, 2);
  if (discount < ZERO) {
    throw new SaleValidationError("discount must not be negative.");
  }
  if (discount > subtotal) {
    throw new SaleValidationError(
      `discount (${fromScaled(discount, 2)}) cannot exceed the subtotal (${fromScaled(subtotal, 2)}).`,
    );
  }
  if (subtotal - discount > MAX_AMOUNT) {
    throw new SaleValidationError("Sale total is too large.");
  }
  return summarize(
    priceLines(inputs, discount, true),
    discount,
    sumPayments(request.payments),
  );
}

function sumPayments(payments: readonly SalePaymentRequest[]): bigint {
  return payments.reduce(
    (sum, payment) => sum + toScaled(payment.amount, 2),
    ZERO,
  );
}

/** Checks the client-supplied totals against the recomputed ones (`validateAgainstClient`). */
export function validateAgainstClient(
  request: SaleRequest,
  totals: SaleTotals,
  completing: boolean,
): void {
  if (toScaled(request.totalPrice, 2) !== toScaled(totals.total, 2)) {
    throw new SaleValidationError(
      `totalPrice must be ${totals.total} (subtotal - discount) but was ${request.totalPrice}.`,
    );
  }
  if (toScaled(request.totalPaidPrice, 2) !== toScaled(totals.paid, 2)) {
    throw new SaleValidationError(
      `totalPaidPrice must equal the sum of payments (${totals.paid}) but was ${request.totalPaidPrice}.`,
    );
  }
  const paid = toScaled(totals.paid, 2);
  const total = toScaled(totals.total, 2);
  if (paid > total) {
    throw new SaleValidationError(
      `Payments (${totals.paid}) cannot exceed the sale total (${totals.total}).`,
    );
  }
  if (completing && request.saleType === "DEBIT" && paid !== total) {
    throw new SaleValidationError(
      `A DEBIT sale must be fully paid: payments are ${totals.paid} but the total is ${totals.total}.`,
    );
  }
}

/** Stock is only enforced when a sale is completed; drafts may exceed stock. */
export function requireStock(lines: readonly PricedLine[]): void {
  for (const line of lines) {
    if (toScaled(line.product.stockQuantity, 2) < toScaled(line.quantity, 2)) {
      throw new SaleConflictError(
        `Insufficient stock for product '${line.product.name}': available ${line.product.stockQuantity}, requested ${line.quantity}.`,
      );
    }
  }
}
