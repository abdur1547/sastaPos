import { TaxTreatment } from "../../../../shared/tax/tax-treatment";
import { ProductStatus } from "../../product.model";

export interface ProductFormValue {
  readonly name: string;
  readonly sku: string;
  readonly barcode: string;
  readonly pctCode: string;
  readonly description: string;
  readonly unitPrice: string;
  readonly stockQuantity: string;
  readonly unitsOfMeasureId: string;
  readonly taxClassification: TaxTreatment;
  /** Printed retail price (3rd Schedule only); "" when not used. */
  readonly retailPrice: string;
  /** Reduced rate in percent (reduced-rate only); "" when not used. */
  readonly salesTaxRate: string;
  readonly sroScheduleNo: string;
  readonly sroItemSerialNo: string;
  readonly status: ProductStatus;
}
