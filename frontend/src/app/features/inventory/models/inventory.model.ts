export type StockMovementType =
  | "STOCK_IN"
  | "SALE"
  | "PURCHASE"
  | "SALE_RETURN"
  | "PURCHASE_RETURN"
  | "ADJUSTMENT_IN"
  | "ADJUSTMENT_OUT";

export type StockMovementReason =
  | "RESTOCK"
  | "OPENING_STOCK"
  | "STOCKTAKE"
  | "DAMAGE"
  | "LOSS"
  | "OTHER";

export type CostStatus = "KNOWN" | "UNKNOWN";

export type MovementDirection = "IN" | "OUT";

export type DatePreset =
  | "today"
  | "yesterday"
  | "last7"
  | "thisMonth"
  | "lastMonth"
  | "custom"
  | "all";

export interface OccurredAtRange {
  readonly from: string | null;
  readonly to: string | null;
}

export interface StockMovementItem {
  readonly id: string;
  readonly occurredAt: Date;
  readonly type: StockMovementType;
  readonly direction: MovementDirection;
  readonly movementLabel: string;
  readonly quantity: string;
  readonly quantityIn: string | null;
  readonly quantityOut: string | null;
  readonly quantityBefore: string;
  readonly quantityAfter: string;
  readonly unitCost: string | null;
  readonly valueChange: string | null;
  readonly inventoryValueBefore: string | null;
  readonly inventoryValueAfter: string | null;
  readonly averageCostBefore: string | null;
  readonly averageCostAfter: string | null;
  readonly costStatus: CostStatus;
  readonly description: string;
  readonly reason: StockMovementReason | null;
  readonly reversalOfMovementId: string | null;
  readonly isReversal: boolean;
  readonly productId: string;
  readonly productName: string;
  readonly productSku: string | null;
  readonly productBarcode: string | null;
  readonly productPctCode: string;
  readonly unitName: string;
  readonly unitCode: string;
  readonly allowsFraction: boolean;
  readonly sourceType: "SALE" | "PURCHASE" | "RETURN" | "MANUAL";
  readonly sourceInvoiceNumber: string | null;
  readonly partyName: string | null;
  readonly partyType: "CUSTOMER" | "VENDOR" | null;
  readonly staffName: string | null;
  readonly syncStatus: "SYNCED" | "PENDING";
}

export type InventorySortField =
  | "occurredAt"
  | "productName"
  | "type"
  | "quantity"
  | "quantityAfter"
  | "unitCost"
  | "valueChange"
  | "inventoryValueAfter";

export interface InventorySort {
  readonly field: InventorySortField;
  readonly direction: "asc" | "desc";
}

export interface UnitOfMeasureOption {
  readonly id: string;
  readonly name: string;
  readonly code: string;
}

export interface InventoryFilters {
  readonly search: string;
  readonly datePreset: DatePreset;
  readonly customFrom: string;
  readonly customTo: string;
  readonly productId: string;
  readonly unitOfMeasureId: string;
  readonly type: StockMovementType | "ALL";
  readonly direction: "ALL" | "IN" | "OUT";
  readonly reason: StockMovementReason | "ALL";
  readonly costStatus: "ALL" | "KNOWN" | "UNKNOWN";
  readonly reversalOnly: boolean;
}

export const DEFAULT_INVENTORY_FILTERS: InventoryFilters = {
  search: "",
  datePreset: "all",
  customFrom: "",
  customTo: "",
  productId: "",
  unitOfMeasureId: "",
  type: "ALL",
  direction: "ALL",
  reason: "ALL",
  costStatus: "ALL",
  reversalOnly: false,
};

export interface UnitQuantitySummary {
  readonly unitId: string;
  readonly unitName: string;
  readonly unitCode: string;
  readonly quantityIn: string;
  readonly quantityOut: string;
  readonly netQuantity: string;
}

export interface ProductValuationHistory {
  readonly productId: string;
  readonly productName: string;
  readonly currentStockQuantity: string;
  readonly currentInventoryValue: string | null;
  readonly currentAverageCost: string | null;
  readonly openingQuantity: string | null;
  readonly closingQuantity: string | null;
  readonly openingValue: string | null;
  readonly closingValue: string | null;
}

export interface InventorySummary {
  readonly movementCount: number;
  readonly quantitiesByUnit: readonly UnitQuantitySummary[];
  readonly inventoryValueIn: string;
  readonly inventoryValueOut: string;
  readonly netInventoryValue: string;
  readonly unknownCostCount: number;
  readonly productHistory: ProductValuationHistory | null;
}

export const EMPTY_INVENTORY_SUMMARY: InventorySummary = {
  movementCount: 0,
  quantitiesByUnit: [],
  inventoryValueIn: "0.00",
  inventoryValueOut: "0.00",
  netInventoryValue: "0.00",
  unknownCostCount: 0,
  productHistory: null,
};

export interface InventoryPageRequest {
  readonly pageIndex: number;
  readonly pageSize: number;
}

export interface InventoryPage {
  readonly items: readonly StockMovementItem[];
  readonly total: number;
}

export const PAGE_SIZE_OPTIONS = [10, 20, 50, 100] as const;

export interface ProductOption {
  readonly id: string;
  readonly name: string;
  readonly sku: string | null;
  readonly barcode: string | null;
  readonly stockQuantity: string;
  readonly unitCode: string;
  readonly allowsFraction: boolean;
  readonly averageCost: string | null;
  readonly inventoryValue: string | null;
  readonly costStatus: CostStatus;
}

export interface NewStockAdjustment {
  readonly productId: string;
  readonly type: "ADJUSTMENT_IN" | "ADJUSTMENT_OUT";
  readonly quantity: string;
  readonly reason: StockMovementReason;
  readonly unitCost: string | null;
  readonly description: string;
}

export interface StockAdjustmentAuditItem {
  readonly id: string;
  readonly occurredAt: Date;
  readonly type: StockMovementType;
  readonly reason: StockMovementReason;
  readonly reasonLabel: string;
  readonly productId: string;
  readonly productName: string;
  readonly productSku: string | null;
  readonly productBarcode: string | null;
  readonly unitCode: string;
  readonly quantity: string;
  readonly quantityBefore: string;
  readonly quantityAfter: string;
  readonly unitCost: string | null;
  readonly valueChange: string | null;
  readonly isWriteOff: boolean;
  readonly writeOffAmount: string;
  readonly description: string;
  readonly staffName: string | null;
}

export interface StockAdjustmentAuditSummary {
  readonly totalCount: number;
  readonly writeOffCount: number;
  readonly totalWriteOffAmount: string;
  readonly additionCount: number;
  readonly totalAdditionAmount: string;
  readonly netAdjustedAmount: string;
  readonly quantitiesByUnit: readonly UnitQuantitySummary[];
}

export const EMPTY_STOCK_ADJUSTMENT_SUMMARY: StockAdjustmentAuditSummary = {
  totalCount: 0,
  writeOffCount: 0,
  totalWriteOffAmount: "0.00",
  additionCount: 0,
  totalAdditionAmount: "0.00",
  netAdjustedAmount: "0.00",
  quantitiesByUnit: [],
};

export interface StockAdjustmentFilters {
  readonly search: string;
  readonly datePreset: DatePreset;
  readonly customFrom: string;
  readonly customTo: string;
  readonly productId: string;
  readonly reason: StockMovementReason | "ALL";
  readonly direction: "ALL" | "IN" | "OUT";
}

export const DEFAULT_STOCK_ADJUSTMENT_FILTERS: StockAdjustmentFilters = {
  search: "",
  datePreset: "all",
  customFrom: "",
  customTo: "",
  productId: "",
  reason: "ALL",
  direction: "ALL",
};
