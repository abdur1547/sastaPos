import { randomInt } from "node:crypto";

/** Response envelope exactly as shown in section 2.6 of the FBR technical specification (legacy 2023). */
export interface FbrPostInvoiceResponse {
  $id: string;
  version: string;
  statusCode: number;
  errorMessage: string;
  result: string;
  timestamp: string;
  errors: {
    $id: string;
    $values: string[];
  };
}

/** DI v1.12 response structures */
export interface FbrValidationResponse {
  statusCode: string;
  status: string;
  errorCode: string;
  error: string;
}

export interface FbrItemInvoiceStatus {
  itemSNo: number;
  statusCode: string;
  status: string;
  invoiceNo: string;
  errorCode: string;
  error: string;
}

export interface FbrDiV112Response {
  invoiceNumber: string;
  dated: string;
  validationResponse: FbrValidationResponse;
  invoiceStatuses: FbrItemInvoiceStatus[];
}

const LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

export function randomDigits(length: number): string {
  let digits = "";
  for (let i = 0; i < length; i += 1) {
    digits += randomInt(0, 10).toString();
  }
  return digits;
}

export function randomLetters(length: number): string {
  let letters = "";
  for (let i = 0; i < length; i += 1) {
    letters += LETTERS[randomInt(0, LETTERS.length)];
  }
  return letters;
}

/** Mimics the documented sample tracking number shape, e.g. `900005CLNP5914173522`. */
export function generateTrackingNumber(): string {
  return `${randomDigits(6)}${randomLetters(4)}${randomDigits(10)}`;
}

/** Mimics the documented timestamp shape, e.g. `2023-12-20T16:59:15.4831026+05:00` (7 fractional digits). */
export function formatTimestamp(date: Date, offsetMinutes = 300): string {
  const local = new Date(date.getTime() + offsetMinutes * 60_000);
  const pad = (value: number, width = 2) => value.toString().padStart(width, "0");
  const fraction = `${pad(local.getUTCMilliseconds(), 3)}0000`;
  const sign = offsetMinutes >= 0 ? "+" : "-";
  const absolute = Math.abs(offsetMinutes);
  return (
    `${local.getUTCFullYear()}-${pad(local.getUTCMonth() + 1)}-${pad(local.getUTCDate())}` +
    `T${pad(local.getUTCHours())}:${pad(local.getUTCMinutes())}:${pad(local.getUTCSeconds())}.${fraction}` +
    `${sign}${pad(Math.floor(absolute / 60))}:${pad(absolute % 60)}`
  );
}

export function formatDiDated(date: Date): string {
  const pad = (value: number) => value.toString().padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

export function buildSuccessResponse(now = new Date()): FbrPostInvoiceResponse {
  return {
    $id: "1",
    version: "1.0",
    statusCode: 200,
    errorMessage: "",
    result: generateTrackingNumber(),
    timestamp: formatTimestamp(now),
    errors: {
      $id: "2",
      $values: [],
    },
  };
}

export function buildDiV112SuccessResponse(
  items: Array<{ itemSNo?: number }> = [{ itemSNo: 1 }],
  now = new Date()
): FbrDiV112Response {
  const invoiceNumber = `FBR-${randomDigits(12)}`;
  const itemStatuses: FbrItemInvoiceStatus[] = items.map((item, idx) => ({
    itemSNo: item.itemSNo ?? idx + 1,
    statusCode: "00",
    status: "Valid",
    invoiceNo: `${invoiceNumber}-${item.itemSNo ?? idx + 1}`,
    errorCode: "",
    error: "",
  }));

  return {
    invoiceNumber,
    dated: formatDiDated(now),
    validationResponse: {
      statusCode: "00",
      status: "Valid",
      errorCode: "",
      error: "",
    },
    invoiceStatuses: itemStatuses,
  };
}

export function buildDiV112RejectedResponse(
  errorCode = "ERR_VALIDATION_FAILED",
  error = "Invoice rejected by FBR validation",
  items: Array<{ itemSNo?: number }> = [{ itemSNo: 1 }],
  now = new Date()
): FbrDiV112Response {
  const itemStatuses: FbrItemInvoiceStatus[] = items.map((item, idx) => ({
    itemSNo: item.itemSNo ?? idx + 1,
    statusCode: "01",
    status: "Invalid",
    invoiceNo: "",
    errorCode,
    error,
  }));

  return {
    invoiceNumber: "",
    dated: formatDiDated(now),
    validationResponse: {
      statusCode: "01",
      status: "Invalid",
      errorCode,
      error,
    },
    invoiceStatuses: itemStatuses,
  };
}

export function buildDiV112MixedResponse(
  items: Array<{ itemSNo?: number }> = [{ itemSNo: 1 }, { itemSNo: 2 }],
  now = new Date()
): FbrDiV112Response {
  const invoiceNumber = `FBR-${randomDigits(12)}`;
  const itemStatuses: FbrItemInvoiceStatus[] = items.map((item, idx) => {
    const sNo = item.itemSNo ?? idx + 1;
    if (sNo === 1) {
      return {
        itemSNo: sNo,
        statusCode: "00",
        status: "Valid",
        invoiceNo: `${invoiceNumber}-${sNo}`,
        errorCode: "",
        error: "",
      };
    }
    return {
      itemSNo: sNo,
      statusCode: "01",
      status: "Invalid",
      invoiceNo: "",
      errorCode: "ERR_ITEM_DISALLOW",
      error: "Item rejected by FBR",
    };
  });

  return {
    invoiceNumber,
    dated: formatDiDated(now),
    validationResponse: {
      statusCode: "00",
      status: "Valid",
      errorCode: "",
      error: "",
    },
    invoiceStatuses: itemStatuses,
  };
}
