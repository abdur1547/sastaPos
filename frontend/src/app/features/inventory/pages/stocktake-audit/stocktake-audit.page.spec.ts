import { TestBed } from "@angular/core/testing";
import { provideRouter } from "@angular/router";
import { signal } from "@angular/core";
import { of } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { AuthenticatedUser } from "../../../../core/auth/auth.model";
import { InventoryService } from "../../inventory.service";
import { StocktakeAuditPage } from "./stocktake-audit.page";
import {
  EMPTY_STOCK_ADJUSTMENT_SUMMARY,
  StockAdjustmentAuditItem,
} from "../../models/inventory.model";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

const SAMPLE_AUDIT_ITEM: StockAdjustmentAuditItem = {
  id: "adj-1",
  occurredAt: new Date("2026-05-15T10:00:00Z"),
  type: "ADJUSTMENT_OUT",
  reason: "DAMAGE",
  reasonLabel: "Damage / Spoilage",
  productId: "prod-1",
  productName: "Basmati Rice 25kg",
  productSku: "RICE-25",
  productBarcode: "8901234567890",
  unitCode: "bag",
  quantity: "2.00",
  quantityBefore: "10.00",
  quantityAfter: "8.00",
  unitCost: "2500.000000",
  valueChange: "-5000.00",
  isWriteOff: true,
  writeOffAmount: "5000.00",
  description: "Bags torn during handling",
  staffName: "Admin Owner",
};

describe("StocktakeAuditPage", () => {
  let inventoryServiceMock: {
    watchProducts: jest.Mock;
    watchAuditPage: jest.Mock;
    watchAuditSummary: jest.Mock;
    exportAuditCsv: jest.Mock;
    printAuditReport: jest.Mock;
  };
  let userSignal: ReturnType<typeof signal<AuthenticatedUser | null>>;

  beforeEach(() => {
    inventoryServiceMock = {
      watchProducts: jest.fn().mockReturnValue(
        of([
          {
            id: "prod-1",
            name: "Basmati Rice 25kg",
            sku: "RICE-25",
            stockQuantity: "8.00",
            averageCost: "2500.000000",
            inventoryValue: "20000.00",
            costStatus: "KNOWN",
            unitCode: "bag",
            allowsFraction: false,
          },
        ]),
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
          totalWriteOffAmount: "5000.00",
          additionCount: 0,
          totalAdditionAmount: "0.00",
          netAdjustedAmount: "-5000.00",
        }),
      ),
      exportAuditCsv: jest.fn().mockResolvedValue("/downloads/audit.csv"),
      printAuditReport: jest.fn().mockResolvedValue(undefined),
    };

    userSignal = signal({
      id: "user-1",
      name: "Admin Owner",
      role: "OWNER",
      storeId: "store-1",
    });

    TestBed.configureTestingModule({
      imports: [StocktakeAuditPage],
      providers: [
        provideRouter([]),
        { provide: InventoryService, useValue: inventoryServiceMock },
        { provide: AuthService, useValue: { user: userSignal } },
      ],
    });
  });

  afterEach(() => {
    TestBed.resetTestingModule();
    jest.clearAllMocks();
  });

  it("renders heading, metric cards, filters and audit rows", () => {
    const fixture = TestBed.createComponent(StocktakeAuditPage);
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector("h1")?.textContent).toContain(
      "Stocktake & Cost Adjustment Audit Report",
    );
    expect(compiled.querySelector(".metric-strip")).toBeTruthy();
    expect(compiled.querySelector(".filters-box")).toBeTruthy();
    expect(compiled.querySelector(".audit-table")).toBeTruthy();

    expect(compiled.querySelector(".metric-card.is-writeoff")?.textContent).toContain(
      "Rs 5000.00",
    );
    expect(compiled.querySelector(".badge-damage")?.textContent).toContain(
      "Damage / Spoilage",
    );
    expect(compiled.querySelector(".writeoff-tag")?.textContent).toContain(
      "Rs 5000.00",
    );
    expect(compiled.querySelector(".result-count")?.textContent).toContain(
      "1 adjustment",
    );
  });

  it("updates search filter and resets pageIndex", () => {
    const fixture = TestBed.createComponent(StocktakeAuditPage);
    fixture.detectChanges();

    fixture.componentInstance.onSearchChange("Rice");
    expect(fixture.componentInstance["filters"]().search).toBe("Rice");
    expect(fixture.componentInstance["pageIndex"]()).toBe(0);
  });

  it("updates direction filter", () => {
    const fixture = TestBed.createComponent(StocktakeAuditPage);
    fixture.detectChanges();

    fixture.componentInstance.onDirectionChange("OUT");
    expect(fixture.componentInstance["filters"]().direction).toBe("OUT");
  });

  it("updates reason filter", () => {
    const fixture = TestBed.createComponent(StocktakeAuditPage);
    fixture.detectChanges();

    fixture.componentInstance.onReasonChange("DAMAGE");
    expect(fixture.componentInstance["filters"]().reason).toBe("DAMAGE");
  });

  it("updates date preset and custom date filters", () => {
    const fixture = TestBed.createComponent(StocktakeAuditPage);
    fixture.detectChanges();

    fixture.componentInstance.onPresetChange("custom");
    fixture.componentInstance.onCustomFromChange("2026-05-01");
    fixture.componentInstance.onCustomToChange("2026-05-31");

    expect(fixture.componentInstance["filters"]().datePreset).toBe("custom");
    expect(fixture.componentInstance["filters"]().customFrom).toBe("2026-05-01");
    expect(fixture.componentInstance["filters"]().customTo).toBe("2026-05-31");
  });

  it("resets filters on resetFilters call", () => {
    const fixture = TestBed.createComponent(StocktakeAuditPage);
    fixture.detectChanges();

    fixture.componentInstance.onSearchChange("Some search");
    fixture.componentInstance.resetFilters();

    expect(fixture.componentInstance["filters"]().search).toBe("");
  });

  it("calls exportAuditCsv and printAuditReport through service", () => {
    const fixture = TestBed.createComponent(StocktakeAuditPage);
    fixture.detectChanges();

    fixture.componentInstance.exportCsv();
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

  it("handles pagination event", () => {
    const fixture = TestBed.createComponent(StocktakeAuditPage);
    fixture.detectChanges();

    fixture.componentInstance.onPage({
      pageIndex: 1,
      pageSize: 50,
      length: 100,
    });

    expect(fixture.componentInstance["pageIndex"]()).toBe(1);
    expect(fixture.componentInstance["pageSize"]()).toBe(50);
  });
});
