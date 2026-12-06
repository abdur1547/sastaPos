import { InvoiceResponse, ItemStatus, Operation } from "./contract.js";
import { Problem, ValidationResult } from "./validate.js";

/** `dated` as in the samples: "2025-05-13 12:01:41", Pakistan local time, no zone. */
export function formatDated(now: Date): string {
  const pk = new Date(now.getTime() + 5 * 60 * 60_000);
  const iso = pk.toISOString();
  return `${iso.slice(0, 10)} ${iso.slice(11, 19)}`;
}

/** Sample "7000007DI1747119701593": seller NTN/CNIC, "DI", epoch milliseconds (22 digits for NTN). */
export function issueInvoiceNumber(seller: string, now: Date): string {
  return `${seller}DI${now.getTime()}`;
}

/** §4.1.4: header problem, no invoice number, `invoiceStatuses: null`. */
export function headerInvalid(problem: Problem, now: Date): InvoiceResponse {
  return {
    dated: formatDated(now),
    validationResponse: {
      statusCode: "01",
      status: "Invalid",
      errorCode: problem.code,
      error: problem.error,
      invoiceStatuses: null,
    },
  };
}

function itemStatus(operation: Operation, index: number, problem: Problem | null, invoiceNumber?: string): ItemStatus {
  const itemSNo = String(index + 1);
  const head = problem
    ? { itemSNo, statusCode: "01" as const, status: "Invalid" as const }
    : { itemSNo, statusCode: "00" as const, status: "Valid" as const };
  const tail = problem
    ? { errorCode: problem.code, error: problem.error }
    : { errorCode: operation === "validate" ? null : "", error: "" };
  if (operation === "validate") return { ...head, ...tail };
  const invoiceNo = problem || !invoiceNumber ? null : `${invoiceNumber}-${itemSNo}`;
  return { ...head, invoiceNo, ...tail };
}

/**
 * Builds the FBR answer for a validated body.
 * - Any item invalid: §4.1.5 / §4.2.4 shape, top statusCode "00" with status "Invalid", no invoice number.
 * - All valid submit: §4.1.3, invoice number at top level and per item.
 * - All valid validate: §4.2.3, no invoice numbers.
 */
export function buildResponse(
  operation: Operation,
  result: ValidationResult,
  seller: string,
  now: Date,
): InvoiceResponse {
  if (result.header) return headerInvalid(result.header, now);

  const anyInvalid = result.items.some((p) => p !== null);
  const invoiceNumber = operation === "submit" && !anyInvalid ? issueInvoiceNumber(seller, now) : undefined;
  const statuses = result.items.map((p, i) => itemStatus(operation, i, p, invoiceNumber));

  const response: InvoiceResponse = {
    dated: formatDated(now),
    validationResponse: {
      statusCode: "00",
      status: anyInvalid ? "Invalid" : "Valid",
      ...(operation === "validate" ? { errorCode: null } : {}),
      error: "",
      invoiceStatuses: statuses,
    },
  };
  return invoiceNumber ? { invoiceNumber, ...response } : response;
}

/**
 * Not seen from FBR, but the backend must survive it: an invoice number is issued while some items
 * are invalid. The backend should treat it as an unknown outcome, never a plain accept or reject.
 */
export function buildMixed(itemCount: number, seller: string, now: Date): InvoiceResponse {
  const invoiceNumber = issueInvoiceNumber(seller, now);
  const problem: Problem = { code: "0046", error: "Provide rate." };
  return {
    invoiceNumber,
    dated: formatDated(now),
    validationResponse: {
      statusCode: "00",
      status: "Valid",
      error: "",
      invoiceStatuses: Array.from({ length: Math.max(itemCount, 2) }, (_, i) =>
        itemStatus("submit", i, i === 0 ? null : problem, invoiceNumber),
      ),
    },
  };
}
