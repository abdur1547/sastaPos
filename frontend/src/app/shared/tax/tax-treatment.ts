import { fromScaled, toScaled } from "../utils/decimal";

/**
 * The one sales tax treatment of a product. Shelf prices include tax: the treatment only decides
 * how much of the price is sales tax and what FBR is told about it.
 *
 * Mirrors the backend's `product/SalesTaxTreatment.java`; keep both in step.
 */
export type TaxTreatment =
  | "STANDARD_RATED"
  | "THIRD_SCHEDULE"
  | "REDUCED_RATED"
  | "ZERO_RATED"
  | "EXEMPT";

export const DEFAULT_TAX_TREATMENT: TaxTreatment = "STANDARD_RATED";

/** Standard sales tax rate in percent (Sales Tax Act 1990 s. 3(1)); also used by 3rd Schedule goods. */
export const STANDARD_SALES_TAX_RATE = "18.00";

export interface TaxTreatmentOption {
  readonly value: TaxTreatment;
  readonly label: string;
  /** One-line explanation shown under the option. */
  readonly hint: string;
}

export const TAX_TREATMENT_OPTIONS: readonly TaxTreatmentOption[] = [
  {
    value: "STANDARD_RATED",
    label: "Standard rate (18%)",
    hint: "Most goods. Tax is included in the shelf price.",
  },
  {
    value: "THIRD_SCHEDULE",
    label: "3rd Schedule (printed retail price)",
    hint: "Packaged goods with a printed retail price (drinks, soap, biscuits). Tax is worked out from the printed price, even if you sell for less.",
  },
  {
    value: "REDUCED_RATED",
    label: "Reduced rate (8th Schedule)",
    hint: "Goods FBR taxes at a lower rate (e.g. 10%, 1%). Enter the rate and SRO reference.",
  },
  {
    value: "ZERO_RATED",
    label: "Zero-rated (5th Schedule)",
    hint: "Tax is 0% but the goods are still taxable. Needs an SRO reference.",
  },
  {
    value: "EXEMPT",
    label: "Exempt (6th Schedule)",
    hint: "No sales tax (e.g. fresh food, some staples). Needs an SRO reference.",
  },
];

/** The product fields that describe its sales tax treatment. */
export interface ProductTaxFields {
  readonly taxClassification: TaxTreatment;
  /** Printed retail price per unit (3rd Schedule only), 2-decimal string. */
  readonly retailPrice: string | null;
  /** Rate in percent (reduced rate only), e.g. "10.00". */
  readonly salesTaxRate: string | null;
  readonly sroScheduleNo: string | null;
  readonly sroItemSerialNo: string | null;
}

export function isTaxTreatment(value: unknown): value is TaxTreatment {
  return TAX_TREATMENT_OPTIONS.some((option) => option.value === value);
}

export function taxTreatmentLabel(treatment: TaxTreatment): string {
  return (
    TAX_TREATMENT_OPTIONS.find((option) => option.value === treatment)?.label ??
    treatment
  );
}

/** Whether the treatment needs an SRO schedule and item serial number. */
export function needsSro(treatment: TaxTreatment): boolean {
  return (
    treatment === "REDUCED_RATED" ||
    treatment === "ZERO_RATED" ||
    treatment === "EXEMPT"
  );
}

/** Sales tax rate in percent for a treatment, as a 4-decimal string (e.g. "18.0000"). */
export function taxRatePercent(
  treatment: TaxTreatment,
  reducedRate: string | null,
): string {
  switch (treatment) {
    case "STANDARD_RATED":
    case "THIRD_SCHEDULE":
      return fromScaled(toScaled(STANDARD_SALES_TAX_RATE, 4), 4);
    case "REDUCED_RATED":
      return reducedRate ? fromScaled(toScaled(reducedRate, 4), 4) : "0.0000";
    case "ZERO_RATED":
    case "EXEMPT":
      return "0.0000";
  }
}

/** FBR "saleType" (transaction type description, DI API v1.12 annexure). */
export function fbrSaleType(treatment: TaxTreatment): string {
  switch (treatment) {
    case "STANDARD_RATED":
      return "Goods at standard rate (default)";
    case "THIRD_SCHEDULE":
      return "3rd Schedule Goods";
    case "REDUCED_RATED":
      return "Goods at Reduced Rate";
    case "ZERO_RATED":
      return "Goods at zero-rate";
    case "EXEMPT":
      return "Exempt goods";
  }
}

/** FBR "rate" text: "18%", "17.5%", "0%" or "Exempt". */
export function fbrRateLabel(treatment: TaxTreatment, ratePercent: string): string {
  if (treatment === "EXEMPT") {
    return "Exempt";
  }
  const [whole, fraction = ""] = ratePercent.split(".");
  const trimmed = fraction.replace(/0+$/, "");
  return `${Number(whole)}${trimmed ? `.${trimmed}` : ""}%`;
}

/**
 * The first problem with a product's tax fields, or null when FBR has what it needs.
 * Same rules as the backend's `SalesTaxTreatment.validate`.
 */
export function taxFieldsError(fields: ProductTaxFields): string | null {
  switch (fields.taxClassification) {
    case "STANDARD_RATED":
      return null;
    case "THIRD_SCHEDULE":
      return isPositive(fields.retailPrice)
        ? null
        : "Enter the printed retail price for 3rd Schedule goods.";
    case "REDUCED_RATED":
      if (
        !isPositive(fields.salesTaxRate) ||
        toScaled(fields.salesTaxRate as string, 4) >=
          toScaled(STANDARD_SALES_TAX_RATE, 4)
      ) {
        return `Enter a reduced rate above 0% and below ${STANDARD_SALES_TAX_RATE.replace(/\.00$/, "")}%.`;
      }
      return sroError(fields);
    case "ZERO_RATED":
    case "EXEMPT":
      return sroError(fields);
  }
}

function sroError(fields: ProductTaxFields): string | null {
  if (!fields.sroScheduleNo?.trim()) {
    return "Select the SRO schedule for this tax treatment.";
  }
  if (!fields.sroItemSerialNo?.trim()) {
    return "Enter the SRO item number for this tax treatment.";
  }
  return null;
}

function isPositive(value: string | null): boolean {
  if (value === null || !/^\d+(\.\d+)?$/.test(value.trim())) {
    return false;
  }
  return toScaled(value.trim(), 4) > 0n;
}
