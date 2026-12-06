/**
 * Wire contract of FBR Digital Invoicing API v1.12 (PRAL technical documentation, 24 July 2025).
 * Section numbers refer to that PDF. Values marked "mock assumption" are not in the PDF.
 */

/** §4.1 / §4.2 paths. The PDF says sandbox/production routing is by token; examples use `_sb` paths. */
export const PATHS = {
  sandboxSubmit: "/di_data/v1/di/postinvoicedata_sb",
  productionSubmit: "/di_data/v1/di/postinvoicedata",
  sandboxValidate: "/di_data/v1/di/validateinvoicedata_sb",
  productionValidate: "/di_data/v1/di/validateinvoicedata",
} as const;

export const ALL_PATHS = Object.values(PATHS);

export type Operation = "submit" | "validate";
export type Environment = "sandbox" | "production";

export function describePath(path: string): { operation: Operation; environment: Environment } {
  return {
    operation: path.includes("validateinvoicedata") ? "validate" : "submit",
    environment: path.endsWith("_sb") ? "sandbox" : "production",
  };
}

/** §4.1.1 request body (header). */
export interface InvoiceRequest {
  invoiceType?: unknown;
  invoiceDate?: unknown;
  sellerNTNCNIC?: unknown;
  sellerBusinessName?: unknown;
  sellerProvince?: unknown;
  sellerAddress?: unknown;
  buyerNTNCNIC?: unknown;
  buyerBusinessName?: unknown;
  buyerProvince?: unknown;
  buyerAddress?: unknown;
  buyerRegistrationType?: unknown;
  invoiceRefNo?: unknown;
  scenarioId?: unknown;
  items?: unknown;
}

/** §4.1.3–4.1.5 / §4.2.3–4.2.4 response. Note `invoiceStatuses` sits inside `validationResponse`. */
export interface ItemStatus {
  itemSNo: string;
  statusCode: "00" | "01";
  status: "Valid" | "Invalid";
  invoiceNo?: string | null; // submit only
  errorCode: string | null;
  error: string;
}

export interface InvoiceResponse {
  invoiceNumber?: string; // only when FBR issued one
  dated: string;
  validationResponse: {
    statusCode: "00" | "01";
    status: string;
    errorCode?: string | null;
    error: string;
    invoiceStatuses: ItemStatus[] | null;
  };
}

/** §7 Sales error codes used by this mock (MESSAGE_DESC column). */
export const ERRORS = {
  "0001": "Seller not registered for sales tax, please provide valid registration/NTN.",
  "0002": "Invalid Buyer Registration No or NTN",
  "0003": "Provide proper invoice type.",
  "0009": "Provide Buyer registration No.",
  "0010": "Provide Buyer Name.",
  "0012": "Provide Buyer Registration Type",
  "0013": "Provide valid Sale type.",
  "0018": "Please provide Sales Tax/FED in ST Mode",
  "0021": "Please provide Value of Sales Excl. ST /Quantity",
  "0026": "Invoice Reference No. is required.",
  "0042": "Provide invoice date.",
  "0044": "Provide HS Code.",
  "0046": "Provide rate.",
  "0052": "Provide proper HS Code with invoice no. null",
  "0053": "Provided buyer registration type is invalid",
  "0058": "Self-invoicing not allowed",
  "0073": "Provide Sale Origination Province of Supplier",
  "0074": "Provide Destination of Supply",
  "0099": "Provide uom. UOM is not valid. UOM must be according to given HS Code",
  "0104": "The calculated percentage sales tax does not match.",
  "0108": "Invalid Seller Registration No or NTN",
  "0113": 'Date is not in proper format, please provide date in "YYYY-MM-DD" format. For example: 2025-05-25',
  "0300": "Provided decimal value is not valid at field",
  "0401": "The provided seller NTN/CNIC does not have a valid or authorized access token",
} as const;

export type ErrorCode = keyof typeof ERRORS;

export const INVOICE_TYPES = ["Sale Invoice", "Debit Note"];
export const BUYER_REGISTRATION_TYPES = ["Registered", "Unregistered"];

/** Mock assumption: names as the provinces reference API (§5.1) may spell them; compared case-insensitively. */
export const PROVINCES = [
  "Punjab",
  "Sindh",
  "Khyber Pakhtunkhwa",
  "Balochistan",
  "Islamabad",
  "Capital Territory",
  "Gilgit-Baltistan",
  "Gilgit Baltistan",
  "Azad Jammu and Kashmir",
  "AJK",
];

/**
 * UoM descriptions (reference API §5.6). The PDF samples use "Numbers, pieces, units"; the POS seeds
 * "Pieces". Both are accepted until the sandbox confirms the spelling.
 */
export const UOMS = [
  "Numbers, pieces, units",
  "Pieces",
  "KG",
  "Gram",
  "Liter",
  "40KG",
  "Packs",
  "Dozen",
  "MT",
  "Meter",
  "Pair",
  "SET",
  "Sq Yard",
  "KWH",
  "MMBTU",
  "Carat",
  "Cubic Metre",
  "Gallon",
  "Kilogram",
  "Pound",
  "Timber Logs",
  "Square Foot",
  "Square Metre",
  "Thousand Unit",
  "Mega Watt",
  "Foot",
  "Barrels",
  "Number",
  "Bill of lading",
  "Others",
];

/** §9 sandbox scenarios and the sale type each expects. */
export const SCENARIO_SALE_TYPES: Record<string, string> = {
  SN001: "Goods at Standard Rate (default)",
  SN002: "Goods at Standard Rate (default)",
  SN005: "Goods at Reduced Rate",
  SN006: "Exempt Goods",
  SN007: "Goods at zero-rate",
  SN008: "3rd Schedule Goods",
  SN017: "Goods (FED in ST Mode)",
  SN018: "Services (FED in ST Mode)",
  SN019: "Services",
  SN026: "Goods at Standard Rate (default)",
  SN027: "3rd Schedule Goods",
  SN028: "Goods at Reduced Rate",
};
