import { TestBed } from "@angular/core/testing";
import { ActivatedRoute } from "@angular/router";
import { signal } from "@angular/core";
import { MatDialog } from "@angular/material/dialog";
import { of } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { AuthenticatedUser } from "../../../../core/auth/auth.model";
import { InventoryService } from "../../inventory.service";
import { InventoryState } from "../../inventory.state";
import { InventoryPage } from "./inventory.page";
import {
  DEFAULT_INVENTORY_FILTERS,
  EMPTY_INVENTORY_SUMMARY,
  NewStockAdjustment,
  StockMovementItem,
} from "../../models/inventory.model";
import { StockMovementDetailDialogComponent } from "../../components/stock-movement-detail-dialog/stock-movement-detail-dialog.component";
import { InventoryAdjustmentDialogComponent } from "../../components/inventory-adjustment-dialog/inventory-adjustment-dialog.component";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

const SAMPLE_ITEM: StockMovementItem = {
  id: "mov-1",
  productId: "prod-1",
  productName: "Wheat Flour 10kg",
  sku: "WF-10KG",
  barcode: "8901234567890",
  unitCode: "bag",
  type: "ADJUSTMENT_IN",
  label: "Manual Adjustment (In)",
  direction: "IN",
  quantity: "5.00",
  unitCost: "1200.0000",
  valueChange: "6000.00",
  stockBefore: "10.00",
  stockAfter: "15.00",
  carryingCostBefore: "1150.0000",
  carryingCostAfter: "1166.6667",
  carryingValueBefore: "11500.00",
  carryingValueAfter: "17500.00",
  costStatus: "KNOWN",
  occurredAt: "2026-04-10 14:30:00",
  reason: "PURCHASE_RECEIPT",
  actorName: "Admin Owner",
  reversalOfMovementId: null,
  isReversal: false,
};

describe("InventoryPage", () => {
  let inventoryServiceMock: {
    watchProducts: jest.Mock;
    watchPage: jest.Mock;
    watchSummary: jest.Mock;
    recordAdjustment: jest.Mock;
    exportCsv: jest.Mock;
    printReport: jest.Mock;
  };
  let userSignal: ReturnType<typeof signal<AuthenticatedUser | null>>;
  let dialogMock: {
    open: jest.Mock;
  };

  function configure(
    productIdParam: string | null = null,
    role: "OWNER" | "CASHIER" = "OWNER",
  ) {
    inventoryServiceMock = {
      watchProducts: jest.fn().mockReturnValue(
        of([
          {
            id: "prod-1",
            name: "Wheat Flour 10kg",
            sku: "WF-10KG",
            stockQuantity: "10.00",
            averageCost: "1150.0000",
            inventoryValue: "11500.00",
            costStatus: "KNOWN",
            unitCode: "bag",
            allowsFraction: false,
          },
        ]),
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
      recordAdjustment: jest.fn().mockResolvedValue("mov-new"),
      exportCsv: jest.fn(),
      printReport: jest.fn(),
    };

    userSignal = signal({
      id: "user-1",
      name: "Admin Owner",
      role,
      storeId: "store-1",
    });

    dialogMock = {
      open: jest.fn(),
    };

    TestBed.configureTestingModule({
      imports: [InventoryPage],
      providers: [
        InventoryState,
        { provide: InventoryService, useValue: inventoryServiceMock },
        { provide: AuthService, useValue: { user: userSignal } },
        { provide: MatDialog, useValue: dialogMock },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              queryParamMap: {
                get: (key: string) =>
                  key === "productId" ? productIdParam : null,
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

  it("renders heading, summary strip, filter bar and journal items", () => {
    configure();
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector("h1")?.textContent).toContain(
      "Stock Movement Journal",
    );
    expect(compiled.querySelector("app-inventory-summary-strip")).toBeTruthy();
    expect(compiled.querySelector("app-inventory-filters")).toBeTruthy();
    expect(compiled.querySelector("app-inventory-table")).toBeTruthy();
    expect(compiled.querySelector(".result-count")?.textContent).toContain(
      "1 movement",
    );
  });

  it("initializes productId filter when passed in query params", () => {
    configure("prod-123");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const state = TestBed.inject(InventoryState);
    expect(state.filters().productId).toBe("prod-123");
  });

  it("hides New Adjustment button when user is CASHIER", () => {
    configure(null, "CASHIER");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    const adjustmentBtn = compiled.querySelector(".primary-button");
    expect(adjustmentBtn).toBeNull();
  });

  it("shows New Adjustment button when user is OWNER and triggers dialog", async () => {
    configure(null, "OWNER");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const adjustmentData: NewStockAdjustment = {
      productId: "prod-1",
      direction: "IN",
      quantity: 5,
      unitCost: 1200,
      reason: "MANUAL_COUNT_FOUND",
      notes: "Inventory verification found surplus",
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
    configure(null, "OWNER");
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    const adjustmentData: NewStockAdjustment = {
      productId: "prod-1",
      direction: "OUT",
      quantity: 1,
      unitCost: null,
      reason: "DAMAGED_EXPIRED",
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

    const tableComponent = fixture.debugElement.nativeElement.querySelector(
      "app-inventory-table",
    );
    expect(tableComponent).toBeTruthy();

    fixture.componentInstance.openDetail(SAMPLE_ITEM);
    expect(dialogMock.open).toHaveBeenCalledWith(
      StockMovementDetailDialogComponent,
      expect.objectContaining({
        data: SAMPLE_ITEM,
        width: "680px",
      }),
    );
  });

  it("triggers exportCsv and printReport through inventoryService", () => {
    configure();
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();

    fixture.componentInstance.exportCsv();
    expect(inventoryServiceMock.exportCsv).toHaveBeenCalledWith(
      [SAMPLE_ITEM],
      expect.objectContaining({ movementCount: 1 }),
    );

    fixture.componentInstance.printReport();
    expect(inventoryServiceMock.printReport).toHaveBeenCalledWith(
      [SAMPLE_ITEM],
      expect.objectContaining({ movementCount: 1 }),
    );
  });

  it("updates pageIndex and pageSize when pagination event fires", () => {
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

  it("updates filters and resets pageIndex to 0 on filter change", () => {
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
});
