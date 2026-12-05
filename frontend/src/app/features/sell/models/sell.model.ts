import { TaxTreatment } from "../../../shared/tax/tax-treatment";

/** Product as the counter needs it: shelf price, stock, unit rules and its sales tax treatment. */
export interface SellProduct {
  readonly id: string;
  readonly name: string;
  readonly sku: string | null;
  readonly barcode: string | null;
  readonly pctCode?: string | null;
  /** Shelf price per unit, tax included. Decimal string, e.g. "420.00". */
  readonly unitPrice: string;
  readonly stockQuantity: string;
  readonly allowsFraction: boolean;
  readonly unitName: string;
  /** FBR unit name sent as "uoM" (case-sensitive), e.g. "Pieces". */
  readonly fbrUom?: string | null;
  readonly taxClassification: TaxTreatment;
  /** Sales tax rate in percent from the treatment, e.g. "18.0000"; included in the shelf price. */
  readonly taxRate: string;
  /** Printed retail price per unit (3rd Schedule only). */
  readonly retailPrice?: string | null;
  readonly sroScheduleNo?: string | null;
  readonly sroItemSerialNo?: string | null;
}

export interface SellCustomer {
  readonly id: string;
  readonly name: string;
  readonly phoneNumber: string | null;
  readonly accountBalance: string;
}

/** An IN_PROGRESS (draft) sale shown in the pending bills bar. */
export interface PendingBill {
  readonly id: string;
  readonly label: string;
}
