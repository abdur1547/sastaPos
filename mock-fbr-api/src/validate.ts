import {
  BUYER_REGISTRATION_TYPES,
  Environment,
  ErrorCode,
  ERRORS,
  INVOICE_TYPES,
  InvoiceRequest,
  PROVINCES,
  SCENARIO_SALE_TYPES,
  UOMS,
} from "./contract.js";

export interface Problem {
  code: ErrorCode | "";
  error: string;
}

export interface ValidationResult {
  /** Header problem: FBR answers statusCode "01" with `invoiceStatuses: null` (§4.1.4). */
  header: Problem | null;
  /** One entry per item, `null` when the item is valid (§4.1.5). */
  items: Array<Problem | null>;
  /** Things real FBR may or may not reject; logged, never failed. */
  warnings: string[];
}

const problem = (code: ErrorCode, detail?: string): Problem => ({
  code,
  error: detail ? `${ERRORS[code]} ${detail}` : ERRORS[code],
});

const text = (value: unknown): string => (typeof value === "string" ? value.trim() : "");
const isNumber = (value: unknown): value is number => typeof value === "number" && Number.isFinite(value);
const sameText = (a: string, b: string) => a.toLowerCase() === b.toLowerCase();
const oneOf = (value: string, allowed: readonly string[]) => allowed.some((a) => sameText(a, value));

/** NTN is 7 digits (9 with the check digit form), CNIC is 13 digits. */
const NTN_OR_CNIC = /^(\d{7}|\d{9}|\d{13})$/;
const SELLER_NTN_OR_CNIC = /^(\d{7}|\d{13})$/;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;
const HS_CODE = /^\d{4}\.\d{2,4}(\.\d{2,4})?$/;
const SCENARIO = /^SN0(0[1-9]|1\d|2[0-8])$/;

function validDate(value: string): boolean {
  if (!ISO_DATE.test(value)) return false;
  const parsed = new Date(`${value}T00:00:00Z`);
  return !Number.isNaN(parsed.getTime()) && parsed.toISOString().startsWith(value);
}

/** Returns a header problem, checking fields in the order FBR documents them. */
function validateHeader(
  body: InvoiceRequest,
  environment: Environment,
  tokenSeller: string | undefined,
  warnings: string[],
): Problem | null {
  const invoiceType = text(body.invoiceType);
  if (!invoiceType || !INVOICE_TYPES.includes(invoiceType)) return problem("0003");

  const invoiceDate = text(body.invoiceDate);
  if (!invoiceDate) return problem("0042");
  if (!validDate(invoiceDate)) return problem("0113");

  const seller = text(body.sellerNTNCNIC);
  if (!SELLER_NTN_OR_CNIC.test(seller)) return problem("0108");
  if (tokenSeller !== undefined && tokenSeller !== seller) return problem("0401");
  if (!text(body.sellerBusinessName)) return problem("0001");
  if (!oneOf(text(body.sellerProvince), PROVINCES)) return problem("0073");

  const registration = text(body.buyerRegistrationType);
  if (!registration) return problem("0012");
  if (!BUYER_REGISTRATION_TYPES.includes(registration)) return problem("0053");

  const buyer = text(body.buyerNTNCNIC);
  if (registration === "Registered") {
    if (!buyer) return problem("0009");
    if (!NTN_OR_CNIC.test(buyer)) return problem("0002");
    if (buyer === seller) return problem("0058");
  } else if (buyer && !NTN_OR_CNIC.test(buyer)) {
    return problem("0002");
  }
  if (!text(body.buyerBusinessName)) return problem("0010");
  if (!oneOf(text(body.buyerProvince), PROVINCES)) return problem("0074");

  if (invoiceType === "Debit Note" && !text(body.invoiceRefNo)) return problem("0026");

  const scenario = text(body.scenarioId);
  if (environment === "sandbox") {
    // Mock assumption: §4.1 marks scenarioId "Required for Sandbox only" but lists no error code.
    if (!SCENARIO.test(scenario)) {
      return { code: "", error: `Provide valid scenarioId (SN001-SN028) for sandbox. Received: "${scenario}"` };
    }
  } else if (scenario) {
    warnings.push(`scenarioId "${scenario}" sent to production; FBR documents it for sandbox only`);
  }

  if (!Array.isArray(body.items) || body.items.length === 0) {
    return { code: "", error: "Provide at least one item." };
  }
  return null;
}

function validateItem(
  raw: unknown,
  index: number,
  scenarioSaleType: string | undefined,
  warnings: string[],
): Problem | null {
  const sNo = index + 1;
  if (raw === null || typeof raw !== "object") return { code: "", error: `Item ${sNo} is not an object.` };
  const item = raw as Record<string, unknown>;

  const hsCode = text(item.hsCode);
  if (!hsCode) return problem("0044");
  if (!HS_CODE.test(hsCode)) return { code: "0052", error: `Please provide valid HS Code against invoice no: ${hsCode}` };

  const rate = text(item.rate);
  if (!rate) return problem("0046");

  const uoM = text(item.uoM);
  if (!oneOf(uoM, UOMS)) return problem("0099", `Received: "${uoM}"`);

  const saleType = text(item.saleType);
  if (!saleType) return problem("0013");
  if (scenarioSaleType && !sameText(saleType, scenarioSaleType)) {
    warnings.push(`item ${sNo}: saleType "${saleType}" differs from the scenario's "${scenarioSaleType}"`);
  }

  const required = ["quantity", "valueSalesExcludingST", "salesTaxApplicable", "totalValues",
    "fixedNotifiedValueOrRetailPrice", "salesTaxWithheldAtSource"] as const;
  const optional = ["extraTax", "furtherTax", "fedPayable", "discount"] as const;
  for (const field of required) {
    if (!isNumber(item[field])) {
      if (field === "salesTaxApplicable") return problem("0018");
      if (field === "quantity" || field === "valueSalesExcludingST") return problem("0021");
      return { code: "0300", error: `${ERRORS["0300"]} ${field} at item ${sNo}` };
    }
  }
  for (const field of optional) {
    if (item[field] !== undefined && !isNumber(item[field])) {
      return { code: "0300", error: `${ERRORS["0300"]} ${field} at item ${sNo}` };
    }
  }
  if ((item.quantity as number) <= 0) return problem("0021");

  // §7 0104: tax at a percentage rate must match value excl. ST × rate (1 rupee tolerance).
  // 3rd Schedule tax is on the retail price by a formula not yet certified, so it only warns.
  const percent = /^(\d+(\.\d+)?)%$/.exec(rate);
  if (percent) {
    const thirdSchedule = /3rd schedule/i.test(saleType);
    if (thirdSchedule && !((item.fixedNotifiedValueOrRetailPrice as number) > 0)) {
      warnings.push(`item ${sNo}: 3rd Schedule goods sent with fixedNotifiedValueOrRetailPrice 0`);
    }
    const expected = ((item.valueSalesExcludingST as number) * Number(percent[1])) / 100;
    const actual = item.salesTaxApplicable as number;
    if (Math.abs(expected - actual) > 1) {
      const detail = `Expected about ${expected.toFixed(2)}, received ${actual} at item ${sNo}.`;
      if (!thirdSchedule) return problem("0104", detail);
      warnings.push(`item ${sNo}: ${detail} (3rd Schedule, not enforced)`);
    }
  }
  return null;
}

export function validateInvoice(
  body: InvoiceRequest,
  environment: Environment,
  tokenSeller?: string,
): ValidationResult {
  const warnings: string[] = [];
  const header = validateHeader(body, environment, tokenSeller, warnings);
  if (header) return { header, items: [], warnings };

  const scenarioSaleType = SCENARIO_SALE_TYPES[text(body.scenarioId)];
  const items = (body.items as unknown[]).map((item, index) =>
    validateItem(item, index, scenarioSaleType, warnings),
  );
  return { header: null, items, warnings };
}
