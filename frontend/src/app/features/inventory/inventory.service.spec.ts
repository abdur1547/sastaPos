import { TestBed } from "@angular/core/testing";
import { of } from "rxjs";

import { AuthService } from "../../core/auth/auth.service";
import { FileExportService } from "../../core/export/file-export.service";
import { StoreRepository } from "../store/store.repository";
import { InventoryRepository } from "./data/inventory.repository";
import {
  InventoryService,
  resolveOccurredAtRange,
  resolveInventoryReportDates,
  buildClientInventoryReportCsv,
  buildClientAuditReportCsv,
} from "./inventory.service";
import { toSqliteUtc } from "./data/inventory-row.mapper";
import {
  DEFAULT_INVENTORY_FILTERS,
  DEFAULT_INVENTORY_SORT,
} from "./inventory.state";
import {
  DEFAULT_STOCK_ADJUSTMENT_FILTERS,
  EMPTY_STOCK_ADJUSTMENT_SUMMARY,
  StockAdjustmentAuditItem,
  StockMovementItem,
} from "./models/inventory.model";

jest.mock("../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("InventoryService", () => {
  let service: InventoryService;
  const repositoryMock = {
    watchPage: jest.fn(),
    watchSummary: jest.fn(),
    watchProductHistory: jest.fn(),
    watchProducts: jest.fn(),
    watchUnitsOfMeasure: jest.fn(),
    watchAuditPage: jest.fn(),
    watchAuditSummary: jest.fn(),
    recordAdjustment: jest.fn(),
  };

  const authMock = {
    user: jest.fn().mockReturnValue({
      id: "user-1",
      name: "Owner User",
      role: "OWNER",
      storeId: "store-1",
    }),
  };

  const storeRepoMock = {
    findById: jest
      .fn()
      .mockResolvedValue({ id: "store-1", name: "My Store", ntn: "1234567-8" }),
  };

  const fileExportMock = {
    saveAndNotify: jest.fn().mockResolvedValue("/downloads/test.csv"),
  };

  beforeEach(() => {
    jest.clearAllMocks();
    repositoryMock.watchPage.mockReturnValue(of({ items: [], total: 0 }));
    repositoryMock.watchSummary.mockReturnValue(
      of({
        movementCount: 0,
        quantitiesByUnit: [],
        inventoryValueIn: "0.00",
        inventoryValueOut: "0.00",
        netInventoryValue: "0.00",
        unknownCostCount: 0,
        productHistory: null,
      }),
    );
    repositoryMock.watchProducts.mockReturnValue(of([]));
    repositoryMock.watchUnitsOfMeasure.mockReturnValue(of([]));
    repositoryMock.watchAuditPage.mockReturnValue(of({ items: [], total: 0 }));
    repositoryMock.watchAuditSummary.mockReturnValue(
      of(EMPTY_STOCK_ADJUSTMENT_SUMMARY),
    );

    TestBed.configureTestingModule({
      providers: [
        InventoryService,
        { provide: InventoryRepository, useValue: repositoryMock },
        { provide: AuthService, useValue: authMock },
        { provide: StoreRepository, useValue: storeRepoMock },
        { provide: FileExportService, useValue: fileExportMock },
      ],
    });
    service = TestBed.inject(InventoryService);
  });

  describe("resolveOccurredAtRange", () => {
    it("resolves today preset into start and end of today", () => {
      const fixedDate = new Date(2026, 4, 15, 12, 0, 0);
      const range = resolveOccurredAtRange("today", "", "", fixedDate);
      expect(range).toEqual({
        from: toSqliteUtc(new Date(2026, 4, 15)),
        to: toSqliteUtc(new Date(2026, 4, 16)),
      });
    });

    it("resolves all preset into null bounds", () => {
      const range = resolveOccurredAtRange("all", "", "");
      expect(range.from).toBeNull();
      expect(range.to).toBeNull();
    });

    it("resolves custom preset properly", () => {
      const range = resolveOccurredAtRange(
        "custom",
        "2026-01-01",
        "2026-01-10",
      );
      expect(range).toEqual({
        from: toSqliteUtc(new Date(2026, 0, 1)),
        to: toSqliteUtc(new Date(2026, 0, 11)),
      });
    });
  });

  describe("resolveInventoryReportDates", () => {
    it("resolves today preset to date string", () => {
      const now = new Date(2026, 10, 5);
      const dates = resolveInventoryReportDates("today", "", "", now);
      expect(dates.fromDateStr).toBe("2026-11-05");
      expect(dates.toDateStr).toBe("2026-11-05");
    });
  });

  describe("watchUnits", () => {
    it("delegates to repository.watchUnitsOfMeasure", (done) => {
      repositoryMock.watchUnitsOfMeasure.mockReturnValue(
        of([{ id: "u-1", name: "Kilogram", code: "kg" }]),
      );
      service.watchUnits().subscribe((units) => {
        expect(units).toHaveLength(1);
        expect(units[0].code).toBe("kg");
        done();
      });
    });
  });

  describe("watchPage and watchSummary", () => {
    it("passes query parameters to repository with store scope", () => {
      service
        .watchPage(DEFAULT_INVENTORY_FILTERS, DEFAULT_INVENTORY_SORT, {
          pageIndex: 0,
          pageSize: 20,
        })
        .subscribe();

      expect(repositoryMock.watchPage).toHaveBeenCalledWith(
        expect.objectContaining({ storeId: "store-1" }),
        DEFAULT_INVENTORY_SORT,
        expect.anything(),
      );
    });

    it("combines summary with product history when productId filter is present", () => {
      repositoryMock.watchProductHistory.mockReturnValue(
        of({
          productId: "p1",
          productName: "Test",
          currentStockQuantity: "10.00",
          currentInventoryValue: "100.00",
          currentAverageCost: "10.0000",
          openingQuantity: null,
          closingQuantity: null,
          openingValue: null,
          closingValue: null,
        }),
      );

      service
        .watchSummary({
          ...DEFAULT_INVENTORY_FILTERS,
          productId: "p1",
        })
        .subscribe((res) => {
          expect(res.productHistory).not.toBeNull();
          expect(res.productHistory?.productName).toBe("Test");
        });

      expect(repositoryMock.watchProductHistory).toHaveBeenCalledWith(
        "store-1",
        "p1",
      );
    });
  });

  describe("watchAuditPage and watchAuditSummary", () => {
    it("delegates to repository with storeId and filters", () => {
      service
        .watchAuditPage(DEFAULT_STOCK_ADJUSTMENT_FILTERS, {
          pageIndex: 0,
          pageSize: 20,
        })
        .subscribe();

      expect(repositoryMock.watchAuditPage).toHaveBeenCalledWith(
        expect.objectContaining({ storeId: "store-1" }),
        expect.objectContaining({ pageSize: 20 }),
      );

      service.watchAuditSummary(DEFAULT_STOCK_ADJUSTMENT_FILTERS).subscribe();
      expect(repositoryMock.watchAuditSummary).toHaveBeenCalledWith(
        expect.objectContaining({ storeId: "store-1" }),
      );
    });
  });

  describe("recordAdjustment", () => {
    it("delegates to repository.recordAdjustment with user and store ids", async () => {
      repositoryMock.recordAdjustment.mockResolvedValue("mov-123");

      const id = await service.recordAdjustment({
        productId: "p1",
        type: "ADJUSTMENT_IN",
        quantity: "5.00",
        reason: "OPENING_STOCK",
        unitCost: "100.00",
        description: "Initial stock",
      });

      expect(id).toBe("mov-123");
      expect(repositoryMock.recordAdjustment).toHaveBeenCalledWith(
        "store-1",
        "user-1",
        expect.anything(),
      );
    });
  });

  describe("exportCsv and exportAuditCsv", () => {
    const sampleItem: StockMovementItem = {
      id: "mov-1",
      occurredAt: new Date("2026-05-15T10:00:00Z"),
      type: "ADJUSTMENT_IN",
      direction: "IN",
      movementLabel: "Stocktake (+)",
      quantity: "5.00",
      quantityIn: "5.00",
      quantityOut: null,
      quantityBefore: "10.00",
      quantityAfter: "15.00",
      unitCost: "100.00",
      valueChange: "500.00",
      inventoryValueBefore: "1000.00",
      inventoryValueAfter: "1500.00",
      averageCostBefore: "100.00",
      averageCostAfter: "100.00",
      costStatus: "KNOWN",
      description: "Audit",
      reason: "STOCKTAKE",
      reversalOfMovementId: null,
      isReversal: false,
      productId: "prod-1",
      productName: "Rice",
      productSku: "SKU-R",
      productBarcode: null,
      productPctCode: "PCT-R",
      unitName: "Kilogram",
      unitCode: "kg",
      allowsFraction: true,
      sourceType: "MANUAL",
      sourceInvoiceNumber: null,
      partyName: null,
      partyType: null,
      staffName: "Alice",
      syncStatus: "SYNCED",
    };

    it("saves CSV via fileExport.saveAndNotify", async () => {
      await service.exportCsv([sampleItem], {
        movementCount: 1,
        quantitiesByUnit: [
          {
            unitId: "u1",
            unitName: "Kilogram",
            unitCode: "kg",
            quantityIn: "5.00",
            quantityOut: "0.00",
            netQuantity: "5.00",
          },
        ],
        inventoryValueIn: "500.00",
        inventoryValueOut: "0.00",
        netInventoryValue: "500.00",
        unknownCostCount: 0,
        productHistory: null,
      });

      expect(fileExportMock.saveAndNotify).toHaveBeenCalledWith(
        expect.objectContaining({
          fileName: expect.stringContaining("inventory-report-"),
          data: expect.stringContaining("Inventory Movement & Valuation Report"),
        }),
      );
    });

    it("saves Audit CSV via fileExport.saveAndNotify", async () => {
      const sampleAuditItem: StockAdjustmentAuditItem = {
        id: "mov-audit-1",
        occurredAt: new Date("2026-05-15T10:00:00Z"),
        type: "ADJUSTMENT_OUT",
        reason: "DAMAGE",
        reasonLabel: "Damage / Spoilage",
        productId: "p1",
        productName: "Rice",
        productSku: "SKU-R",
        productBarcode: null,
        unitCode: "kg",
        quantity: "2.00",
        quantityBefore: "15.00",
        quantityAfter: "13.00",
        unitCost: "100.000000",
        valueChange: "-200.00",
        isWriteOff: true,
        writeOffAmount: "200.00",
        description: "Water damage",
        staffName: "Alice",
      };

      await service.exportAuditCsv([sampleAuditItem], {
        totalCount: 1,
        writeOffCount: 1,
        totalWriteOffAmount: "200.00",
        additionCount: 0,
        totalAdditionAmount: "0.00",
        netAdjustedAmount: "-200.00",
        quantitiesByUnit: [],
      });

      expect(fileExportMock.saveAndNotify).toHaveBeenCalledWith(
        expect.objectContaining({
          fileName: expect.stringContaining("stocktake-audit-"),
          data: expect.stringContaining("Stocktake & Cost Adjustment Audit Report"),
        }),
      );
    });

    it("builds valid CSV string for inventory report and audit report", () => {
      const invCsv = buildClientInventoryReportCsv(
        [sampleItem],
        {
          movementCount: 1,
          quantitiesByUnit: [],
          inventoryValueIn: "500.00",
          inventoryValueOut: "0.00",
          netInventoryValue: "500.00",
          unknownCostCount: 0,
          productHistory: null,
        },
        "My Store",
        "1234567-8",
      );
      expect(invCsv).toContain("Inventory Movement & Valuation Report");
      expect(invCsv).toContain("Rice");

      const auditCsv = buildClientAuditReportCsv(
        [],
        EMPTY_STOCK_ADJUSTMENT_SUMMARY,
        "My Store",
        "1234567-8",
      );
      expect(auditCsv).toContain("Stocktake & Cost Adjustment Audit Report");
    });
  });
});
