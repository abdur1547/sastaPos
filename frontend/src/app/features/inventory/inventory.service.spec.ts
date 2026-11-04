import { TestBed } from "@angular/core/testing";
import { of } from "rxjs";

import { AuthService } from "../../core/auth/auth.service";
import { StoreRepository } from "../stores/store.repository";
import { InventoryRepository } from "./data/inventory.repository";
import { InventoryService, resolveOccurredAtRange } from "./inventory.service";
import { toSqliteUtc } from "./data/inventory-row.mapper";
import {
  DEFAULT_INVENTORY_FILTERS,
  DEFAULT_INVENTORY_SORT,
} from "./inventory.state";
import { InventoryPage, StockMovementItem } from "./models/inventory.model";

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
    recordAdjustment: jest.fn(),
  };

  const authMock = {
    user: jest
      .fn()
      .mockReturnValue({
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

    TestBed.configureTestingModule({
      providers: [
        InventoryService,
        { provide: InventoryRepository, useValue: repositoryMock },
        { provide: AuthService, useValue: authMock },
        { provide: StoreRepository, useValue: storeRepoMock },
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

  describe("watchPage and watchSummary", () => {
    it("delegates to repository with resolved range", () => {
      service
        .watchPage(DEFAULT_INVENTORY_FILTERS, DEFAULT_INVENTORY_SORT, {
          pageIndex: 0,
          pageSize: 20,
        })
        .subscribe();
      expect(repositoryMock.watchPage).toHaveBeenCalledWith(
        expect.objectContaining({ storeId: "store-1" }),
        DEFAULT_INVENTORY_SORT,
        { pageIndex: 0, pageSize: 20 },
      );
    });

    it("returns empty page when store is not loaded", () => {
      authMock.user.mockReturnValueOnce(null);
      let pageResult: InventoryPage | undefined;
      service
        .watchPage(DEFAULT_INVENTORY_FILTERS, DEFAULT_INVENTORY_SORT, {
          pageIndex: 0,
          pageSize: 20,
        })
        .subscribe((res) => {
          pageResult = res;
        });
      expect(pageResult).toEqual({ items: [], total: 0 });
    });
  });

  describe("recordAdjustment", () => {
    it("forwards adjustment to repository with storeId and userId", async () => {
      repositoryMock.recordAdjustment.mockResolvedValueOnce("mov-1");
      const res = await service.recordAdjustment({
        productId: "prod-1",
        type: "ADJUSTMENT_IN",
        quantity: "10.00",
        reason: "STOCKTAKE",
        unitCost: "100.00",
        description: "Test note",
      });
      expect(res).toBe("mov-1");
      expect(repositoryMock.recordAdjustment).toHaveBeenCalledWith(
        "store-1",
        "user-1",
        expect.anything(),
      );
    });
  });

  describe("exportCsv", () => {
    it("creates a download link and triggers click", async () => {
      const mockClick = jest.fn();
      const createElementSpy = jest
        .spyOn(document, "createElement")
        .mockReturnValue({
          click: mockClick,
          set href(_val: string) {},
          set download(_val: string) {},
        } as unknown as HTMLAnchorElement);

      globalThis.URL.createObjectURL = jest.fn().mockReturnValue("blob:test");
      globalThis.URL.revokeObjectURL = jest.fn();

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

      expect(createElementSpy).toHaveBeenCalledWith("a");
      expect(mockClick).toHaveBeenCalled();
    });
  });
});
