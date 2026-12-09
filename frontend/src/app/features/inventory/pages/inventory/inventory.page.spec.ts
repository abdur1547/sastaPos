import { TestBed } from "@angular/core/testing";
import { ActivatedRoute } from "@angular/router";
import { signal } from "@angular/core";
import { MatDialog } from "@angular/material/dialog";
import { of } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { AuthenticatedUser } from "../../../../core/auth/auth.model";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { InventoryService } from "../../inventory.service";
import { InventoryState } from "../../inventory.state";
import { InventoryPage } from "./inventory.page";
import {
  DEFAULT_INVENTORY_FILTERS,
  DEFAULT_STOCK_ADJUSTMENT_FILTERS,
  EMPTY_INVENTORY_SUMMARY,
  EMPTY_STOCK_ADJUSTMENT_SUMMARY,
  NewStockAdjustment,
  StockAdjustmentAuditItem,
  StockMovementItem,
} from "../../models/inventory.model";
import { StockMovementDetailDialogComponent } from "../../components/stock-movement-detail-dialog/stock-movement-detail-dialog.component";
import { InventoryAdjustmentDialogComponent } from "../../components/inventory-adjustment-dialog/inventory-adjustment-dialog.component";
import { InventoryApiService } from "../../services/inventory-api.service";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

const SAMPLE_ITEM: StockMovementItem = {
  id: "mov-1",
  occurredAt: new Date("2026-04-10T14:30:00Z"),
  type: "ADJUSTMENT_IN",
  direction: "IN",
  movementLabel: "Stock Adjustment (In)",
  quantity: "5.00",
  quantityIn: "5.00",
  quantityOut: null,
  quantityBefore: "10.00",
  quantityAfter: "15.00",
  unitCost: "1200.000000",
  valueChange: "6000.00",
  inventoryValueBefore: "11500.00",
  inventoryValueAfter: "17500.00",
  averageCostBefore: "1150.000000",
  averageCostAfter: "1166.666667",
  costStatus: "KNOWN",
  description: "Initial stock addition",
  reason: "OPENING_STOCK",
  reversalOfMovementId: null,
  isReversal: false,
  productId: "prod-1",
  productName: "Wheat Flour 10kg",
  productSku: "WF-10KG",
  productBarcode: "8901234567890",
  productPctCode: "1101.0010",
  unitName: "bag",
  unitCode: "bag",
  allowsFraction: false,
  sourceType: "MANUAL",
  sourceInvoiceNumber: null,
  partyName: null,
  partyType: null,
  staffName: "Admin Owner",
  syncStatus: "SYNCED",
};

const SAMPLE_AUDIT_ITEM: StockAdjustmentAuditItem = {
  id: "adj-1",
  occurredAt: new Date("2026-05-15T10:00:00Z"),
  type: "ADJUSTMENT_OUT",
  reason: "DAMAGE",
  reasonLabel: "Damage / Spoilage",
  productId: "prod-1",
  productName: "Wheat Flour 10kg",
  productSku: "WF-10KG",
  productBarcode: "8901234567890",
  unitCode: "bag",
  quantity: "2.00",
  quantityBefore: "10.00",
  quantityAfter: "8.00",
  unitCost: "1200.000000",
  valueChange: "-2400.00",
  isWriteOff: true,
  writeOffAmount: "2400.00",
  description: "Bags torn during handling",
  staffName: "Admin Owner",
};

describe("InventoryPage", () => {
  let inventoryServiceMock: {
    watchProducts: jest.Mock;
    watchUnits: jest.Mock;
    watchPage: jest.Mock;
    watchSummary: jest.Mock;
    watchAuditPage: jest.Mock;
    watchAuditSummary: jest.Mock;
    recordAdjustment: jest.Mock;
    exportCsv: jest.Mock;
    exportAuditCsv: jest.Mock;
    printReport: jest.Mock;
    printAuditReport: jest.Mock;
  };
  let apiServiceMock: {
    downloadInventoryReport: jest.Mock;
  };
  let fileExportMock: {
    saveAndNotify: jest.Mock;
  };
  let userSignal: ReturnType<typeof signal<AuthenticatedUser | null>>;
  let onlineSignal: ReturnType<typeof signal<boolean>>;
  let dialogMock: {
    open: jest.Mock;
  };

  function configure(
    productIdParam: string | null = null,
    viewParam: string | null = null,
    role: "OWNER" | "CASHIER" = "OWNER",
    isOnline = true,
  ) {
    inventoryServiceMock = {
      watchProducts: jest.fn().mockReturnValue(
        of([
          {
            id: "prod-1",
            name: "Wheat Flour 10kg",
            sku: "WF-10KG",
            stockQuantity: "10.00",
            averageCost: "1150.000000",
            inventoryValue: "11500.00",
            costStatus: "KNOWN",
            unitCode: "bag",
            allowsFraction: false,
          },
        ]),
      ),
      watchUnits: jest.fn().mockReturnValue(
        of([{ id: "u-1", name: "Bag", code: "bag" }]),
      ),
      watchPage: jest.fn().mockReturnValue(
        of({
          items: [SAMPLE_ITEM],
          total: 1,
        }),
      ),
      watchSummary: jest.fn().mockReturnValue(
        of({
          ...EMPTY_INVENTORY_SUMMARY,
          movementCount: 1,
          inventoryValueIn: "6000.00",
          netInventoryValue: "6000.00",
        }),
      ),
      watchAuditPage: jest.fn().mockReturnValue(
        of({
          items: [SAMPLE_AUDIT_ITEM],
          total: 1,
        }),
      ),
      watchAuditSummary: jest.fn().mockReturnValue(
        of({
          ...EMPTY_STOCK_ADJUSTMENT_SUMMARY,
          totalCount: 1,
          writeOffCount: 1,
          totalWriteOffAmount: "2400.00",
          additionCount: 0,
          totalAdditionAmount: "0.00",
          netAdjustedAmount: "-2400.00",
        }),
      ),
      recordAdjustment: jest.fn().mockResolvedValue("mov-new"),
      exportCsv: jest.fn(),
      exportAuditCsv: jest.fn(),
      printReport: jest.fn(),
      printAuditReport: jest.fn(),
    };

    apiServiceMock = {
      downloadInventoryReport: jest
        .fn()
        .mockReturnValue(of(new Blob(["server-csv-content"]))),
    };

    fileExportMock = {
      saveAndNotify: jest.fn().mockResolvedValue("/downloads/file.csv"),
    };

    userSignal = signal<AuthenticatedUser | null>({
      id: "user-1",
      name: "Admin Owner",
      email: "owner@example.com",
      role,
      status: "ACTIVE",
      storeId: "store-1",
    });

    onlineSignal = signal(isOnline);

    dialogMock = {
      open: jest.fn(),
    };

    TestBed.configureTestingModule({
      imports: [InventoryPage],
      providers: [
        InventoryState,
        { provide: InventoryService, useValue: inventoryServiceMock },
        { provide: InventoryApiService, useValue: apiServiceMock },
        { provide: FileExportService, useValue: fileExportMock },
        { provide: OnlineService, useValue: { online: onlineSignal } },
        { provide: AuthService, useValue: { user: userSignal } },
        { provide: MatDialog, useValue: dialogMock },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              queryParamMap: {
                get: (key: string) => {
                  if (key === "productId") return productIdParam;
                  if (key === "view") return viewParam;
                  return null;
                },
              },
            },
          },
        },
      ],
    });
  }

  afterEach(() => {
    TestBed.resetTestingModule();
    jest.clearAllMocks();
  });

  it("renders heading, summary strip, filter bar and journal items in ledger view", () => {
    configure();
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector("h1")?.textContent).toContain(
      "Inventory Movement & Valuation Report",
    );
    expect(compiled.querySelector("app-inventory-summary-strip")).toBeTruthy();
    expect(compiled.querySelector("app-inventory-filters")).toBeTruthy();
    expect(compiled.querySelector("app-inventory-table")).toBeTruthy();
    expect(compiled.querySelector(".result-count")?.textContent).toContain(
      "1 movement",
    );
  });

  it("initializes in audit view when view=audit query param is present", () => {
    configure(null, "audit");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector("h1")?.textContent).toContain(
      "Stocktake & Cost Adjustment Audit Report",
    );
    expect(compiled.querySelector(".metric-strip")).toBeTruthy();
    expect(compiled.querySelector(".filters-box")).toBeTruthy();
    expect(compiled.querySelector(".audit-table")).toBeTruthy();
    expect(
      compiled.querySelector(".metric-card.is-writeoff")?.textContent,
    ).toContain("Rs 2400.00");
    expect(compiled.querySelector(".writeoff-tag")?.textContent).toContain(
      "Rs 2400.00",
    );
    expect(compiled.querySelector(".badge-damage")?.textContent).toContain(
      "Damage / Spoilage",
    );
  });

  it("toggles view between ledger and audit view", () => {
    configure();
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    expect(fixture.componentInstance["activeView"]()).toBe("ledger");

    fixture.componentInstance.setView("audit");
    fixture.detectChanges();

    expect(fixture.componentInstance["activeView"]()).toBe("audit");
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector("h1")?.textContent).toContain(
      "Stocktake & Cost Adjustment Audit Report",
    );

    fixture.componentInstance.setView("ledger");
    fixture.detectChanges();

    expect(fixture.componentInstance["activeView"]()).toBe("ledger");
    expect(compiled.querySelector("h1")?.textContent).toContain(
      "Inventory Movement & Valuation Report",
    );
  });

  it("initializes productId filter when passed in query params", () => {
    configure("prod-123");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const state = TestBed.inject(InventoryState);
    expect(state.filters().productId).toBe("prod-123");
    expect(fixture.componentInstance["auditFilters"]().productId).toBe(
      "prod-123",
    );
  });

  it("hides New Adjustment button when user is CASHIER", () => {
    configure(null, null, "CASHIER");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    const adjustmentBtn = compiled.querySelector(".primary-button");
    expect(adjustmentBtn).toBeNull();
  });

  it("shows New Adjustment button when user is OWNER and triggers dialog", async () => {
    configure(null, null, "OWNER");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const adjustmentData: NewStockAdjustment = {
      productId: "prod-1",
      type: "ADJUSTMENT_IN",
      quantity: "5.00",
      unitCost: "1200.00",
      reason: "OPENING_STOCK",
      description: "Inventory verification found surplus",
    };

    dialogMock.open.mockReturnValue({
      afterClosed: () => of(adjustmentData),
    });

    const compiled = fixture.nativeElement as HTMLElement;
    const adjustmentBtn = compiled.querySelector(
      ".primary-button",
    ) as HTMLButtonElement;
    expect(adjustmentBtn).not.toBeNull();

    await fixture.componentInstance.openNewAdjustment();
    fixture.detectChanges();

    expect(dialogMock.open).toHaveBeenCalledWith(
      InventoryAdjustmentDialogComponent,
      expect.objectContaining({
        data: expect.objectContaining({ preselectedProductId: undefined }),
      }),
    );
    expect(inventoryServiceMock.recordAdjustment).toHaveBeenCalledWith(
      adjustmentData,
    );

    expect(compiled.querySelector(".success-banner")?.textContent).toContain(
      "Stock adjustment recorded successfully",
    );
  });

  it("displays error banner when adjustment recording fails", async () => {
    configure(null, null, "OWNER");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const adjustmentData: NewStockAdjustment = {
      productId: "prod-1",
      type: "ADJUSTMENT_OUT",
      quantity: "1.00",
      unitCost: null,
      reason: "DAMAGE",
      description: "Broken pack",
    };

    inventoryServiceMock.recordAdjustment.mockRejectedValue(
      new Error("Cannot reduce stock below zero"),
    );
    dialogMock.open.mockReturnValue({
      afterClosed: () => of(adjustmentData),
    });

    const compiled = fixture.nativeElement as HTMLElement;
    await fixture.componentInstance.openNewAdjustment();
    fixture.detectChanges();

    expect(compiled.querySelector(".error-banner")?.textContent).toContain(
      "Cannot reduce stock below zero",
    );
  });

  it("opens detail dialog on selectMovement event", () => {
    configure();
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    fixture.componentInstance.openDetail(SAMPLE_ITEM);
    expect(dialogMock.open).toHaveBeenCalledWith(
      StockMovementDetailDialogComponent,
      expect.objectContaining({
        data: SAMPLE_ITEM,
        width: "680px",
      }),
    );
  });

  it("triggers client CSV export and printReport through inventoryService in ledger mode", () => {
    configure();
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    fixture.componentInstance.exportCsvClient();
    expect(inventoryServiceMock.exportCsv).toHaveBeenCalledWith(
      [SAMPLE_ITEM],
      expect.objectContaining({ movementCount: 1 }),
      expect.anything(),
    );

    fixture.componentInstance.printReport();
    expect(inventoryServiceMock.printReport).toHaveBeenCalledWith(
      [SAMPLE_ITEM],
      expect.objectContaining({ movementCount: 1 }),
    );
  });

  it("triggers audit CSV export and printReport through inventoryService in audit mode", () => {
    configure(null, "audit");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    fixture.componentInstance.exportCsvClient();
    expect(inventoryServiceMock.exportAuditCsv).toHaveBeenCalledWith(
      [SAMPLE_AUDIT_ITEM],
      expect.objectContaining({ totalCount: 1 }),
    );

    fixture.componentInstance.printReport();
    expect(inventoryServiceMock.printAuditReport).toHaveBeenCalledWith(
      [SAMPLE_AUDIT_ITEM],
      expect.objectContaining({ totalCount: 1 }),
    );
  });

  it("triggers server CSV fetch when online", () => {
    configure(null, null, "OWNER", true);
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    fixture.componentInstance.exportCsvServer();
    expect(apiServiceMock.downloadInventoryReport).toHaveBeenCalledWith(
      expect.any(String),
      expect.any(String),
      "CSV",
      expect.anything(),
    );
    expect(fileExportMock.saveAndNotify).toHaveBeenCalledWith(
      expect.objectContaining({
        fileName: expect.stringContaining(".csv"),
      }),
    );
  });

  it("triggers server PDF fetch when online", () => {
    configure(null, null, "OWNER", true);
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    fixture.componentInstance.exportPdfServer();
    expect(apiServiceMock.downloadInventoryReport).toHaveBeenCalledWith(
      expect.any(String),
      expect.any(String),
      "PDF",
      expect.anything(),
    );
    expect(fileExportMock.saveAndNotify).toHaveBeenCalledWith(
      expect.objectContaining({
        fileName: expect.stringContaining(".pdf"),
      }),
    );
  });

  it("updates pageIndex and pageSize when pagination event fires in ledger mode", () => {
    configure();
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const state = TestBed.inject(InventoryState);
    fixture.componentInstance.onPage({
      pageIndex: 2,
      pageSize: 50,
      length: 100,
    });
    expect(state.pageIndex()).toBe(2);
    expect(state.pageSize()).toBe(50);
  });

  it("updates filters and resets pageIndex to 0 on filter change in ledger mode", () => {
    configure();
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const state = TestBed.inject(InventoryState);
    state.pageIndex.set(3);

    const newFilters = {
      ...DEFAULT_INVENTORY_FILTERS,
      direction: "IN" as const,
    };
    fixture.componentInstance.onFiltersChange(newFilters);

    expect(state.filters().direction).toBe("IN");
    expect(state.pageIndex()).toBe(0);
  });

  it("updates audit filters and triggers pagination in audit mode", () => {
    configure(null, "audit");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    fixture.componentInstance.onAuditSearchChange("Rice");
    expect(fixture.componentInstance["auditFilters"]().search).toBe("Rice");
    expect(fixture.componentInstance["auditPageIndex"]()).toBe(0);

    fixture.componentInstance.onAuditDirectionChange("OUT");
    expect(fixture.componentInstance["auditFilters"]().direction).toBe("OUT");

    fixture.componentInstance.onAuditPresetChange("custom");
    fixture.componentInstance.onAuditCustomFromChange("2026-05-01");
    fixture.componentInstance.onAuditCustomToChange("2026-05-31");
    expect(fixture.componentInstance["auditFilters"]().datePreset).toBe(
      "custom",
    );
    expect(fixture.componentInstance["auditFilters"]().customFrom).toBe(
      "2026-05-01",
    );
    expect(fixture.componentInstance["auditFilters"]().customTo).toBe(
      "2026-05-31",
    );

    fixture.componentInstance.onAuditProductChange("prod-1");
    expect(fixture.componentInstance["auditFilters"]().productId).toBe("prod-1");

    fixture.componentInstance.onAuditReasonChange("DAMAGE");
    expect(fixture.componentInstance["auditFilters"]().reason).toBe("DAMAGE");

    fixture.componentInstance.onAuditPage({
      pageIndex: 1,
      pageSize: 50,
      length: 100,
    });
    expect(fixture.componentInstance["auditPageIndex"]()).toBe(1);
    expect(fixture.componentInstance["auditPageSize"]()).toBe(50);

    fixture.componentInstance.resetAuditFilters();
    expect(fixture.componentInstance["auditFilters"]()).toEqual(
      DEFAULT_STOCK_ADJUSTMENT_FILTERS,
    );
  });
});
