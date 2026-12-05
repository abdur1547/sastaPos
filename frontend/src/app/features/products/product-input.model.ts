import { TaxTreatment } from "../../shared/tax/tax-treatment";
import { ProductStatus } from "./product.model";

export interface CreateProductInput {
  readonly name: string;
  readonly sku?: string | null;
  readonly barcode?: string | null;
  readonly pctCode: string;
  readonly description?: string | null;
  readonly unitPrice: string;
  readonly stockQuantity?: string;
  readonly unitsOfMeasureId: string;
  readonly taxClassification?: TaxTreatment;
  readonly retailPrice?: string | null;
  readonly salesTaxRate?: string | null;
  readonly sroScheduleNo?: string | null;
  readonly sroItemSerialNo?: string | null;
}

/** Stock changes are handled by stock movements and cannot be edited here. */
export interface UpdateProductInput {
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
