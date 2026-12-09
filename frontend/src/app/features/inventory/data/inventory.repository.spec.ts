import { TestBed } from "@angular/core/testing";
import { of } from "rxjs";

import {
  DatabaseExecutor,
  DatabaseService,
} from "../../../core/database/database.service";
import {
  DEFAULT_INVENTORY_FILTERS,
  DEFAULT_STOCK_ADJUSTMENT_FILTERS,
  InventorySort,
  InventorySummary,
} from "../models/inventory.model";
import { InventoryQuery, InventoryRepository } from "./inventory.repository";

jest.mock("../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

const BASE_QUERY: InventoryQuery = {
  storeId: "store-1",
  filters: DEFAULT_INVENTORY_FILTERS,
  range: { from: "2026-01-01 00:00:00", to: "2026-01-02 00:00:00" },
};

const DEFAULT_SORT: InventorySort = {
  field: "occurredAt",
  direction: "desc",
};

function placeholders(sql: string): number {
  return sql.match(/\?/g)?.length ?? 0;
}

describe("InventoryRepository", () => {
  const watch = jest.fn();
  const execute = jest.fn();
  const getOptional = jest.fn();
  const writeTransaction = jest.fn();
  let repository: InventoryRepository;

  beforeEach(() => {
    watch.mockReset().mockReturnValue(of([]));
    execute.mockReset().mockResolvedValue({ rows: [], rowsAffected: 1 });
    getOptional.mockReset().mockResolvedValue({
      id: "prod-1",
      name: "Flour",
      stock_quantity: "20.00",
      average_cost: "100.000000",
      inventory_value: "2000.00",
      cost_status: "KNOWN",
      allows_fraction: 1,
    });

    writeTransaction
      .mockReset()
      .mockImplementation((op: (tx: DatabaseExecutor) => Promise<string>) =>
        op({
          execute,
          getOptional,
          get: jest.fn(),
          getAll: jest.fn(),
        }),
      );

    TestBed.configureTestingModule({
      providers: [
        {
          provide: DatabaseService,
          useValue: { watch, writeTransaction },
        },
      ],
    });
    repository = TestBed.inject(InventoryRepository);
  });

  describe("watchPage", () => {
    it("queries stock movements within the date range, newest first, and binds every placeholder", () => {
      repository
        .watchPage(BASE_QUERY, DEFAULT_SORT, { pageIndex: 1, pageSize: 20 })
        .subscribe();

      expect(watch).toHaveBeenCalledTimes(1);
      const [sql, parameters] = watch.mock.calls[0];
      expect(sql).toContain("FROM stock_movements m");
      expect(sql).toContain(
        "datetime(COALESCE(m.occurred_at, m.date_created)) >= datetime(?)",
      );
      expect(sql).toContain("LIMIT ? OFFSET ?");
      expect(placeholders(sql)).toBe(parameters.length);
      expect(parameters.slice(-2)).toEqual([20, 20]);
    });

    it("filters by direction IN and OUT with correct type arrays", () => {
      repository
        .watchPage(
          {
            ...BASE_QUERY,
            filters: { ...DEFAULT_INVENTORY_FILTERS, direction: "IN" },
          },
          DEFAULT_SORT,
          { pageIndex: 0, pageSize: 20 },
        )
        .subscribe();

      const [sql, params] = watch.mock.calls[0];
      expect(sql).toContain("m.type IN (?, ?, ?, ?)");
      expect(params).toContain("ADJUSTMENT_IN");
      expect(params).toContain("PURCHASE");
    });

    it("filters by product ID and search term", () => {
      repository
        .watchPage(
          {
            ...BASE_QUERY,
            filters: {
              ...DEFAULT_INVENTORY_FILTERS,
              productId: "prod-123",
              search: "Flour",
            },
          },
          DEFAULT_SORT,
          { pageIndex: 0, pageSize: 20 },
        )
        .subscribe();

      const [sql, params] = watch.mock.calls[0];
      expect(sql).toContain("m.product_id = ?");
      expect(params).toContain("prod-123");
      expect(sql).toContain("p.name LIKE ?");
    });

    it("filters by unitOfMeasureId", () => {
      repository
        .watchPage(
          {
            ...BASE_QUERY,
            filters: {
              ...DEFAULT_INVENTORY_FILTERS,
              unitOfMeasureId: "uom-123",
            },
          },
          DEFAULT_SORT,
          { pageIndex: 0, pageSize: 20 },
        )
        .subscribe();

      const [sql, params] = watch.mock.calls[0];
      expect(sql).toContain("p.units_of_measure_id = ?");
      expect(params).toContain("uom-123");
    });
  });

  describe("watchSummary", () => {
    it("groups by unit and calculates quantities in/out, value in/out and unknown cost counts", () => {
      watch.mockReturnValue(
        of([
          {
            movement_count: 5,
            unit_id: "unit-1",
            unit_name: "Kilogram",
            unit_code: "kg",
            quantity_in: "30.00",
            quantity_out: "10.00",
            val_in: "1500.00",
            val_out: "500.00",
            unknown_count: 1,
          },
        ]),
      );

      let summaryResult: InventorySummary | undefined;
      repository.watchSummary(BASE_QUERY).subscribe((res) => {
        summaryResult = res;
      });

      expect(summaryResult?.movementCount).toBe(5);
      expect(summaryResult?.quantitiesByUnit).toHaveLength(1);
      expect(summaryResult?.quantitiesByUnit[0]).toEqual({
        unitId: "unit-1",
        unitName: "Kilogram",
        unitCode: "kg",
        quantityIn: "30.00",
        quantityOut: "10.00",
        netQuantity: "20.00",
      });
      expect(summaryResult?.inventoryValueIn).toBe("1500.00");
      expect(summaryResult?.inventoryValueOut).toBe("500.00");
      expect(summaryResult?.netInventoryValue).toBe("1000.00");
      expect(summaryResult?.unknownCostCount).toBe(1);
    });
  });

  describe("recordAdjustment", () => {
    it("records an ADJUSTMENT_IN and atomically updates product stock and valuation", async () => {
      const movementId = await repository.recordAdjustment(
        "store-1",
        "user-1",
        {
          productId: "prod-1",
          type: "ADJUSTMENT_IN",
          quantity: "5.00",
          reason: "STOCKTAKE",
          unitCost: "120.000000",
          description: "Physical inventory audit batch",
        },
      );

      expect(typeof movementId).toBe("string");
      expect(writeTransaction).toHaveBeenCalledTimes(1);

      // Verify INSERT into stock_movements
      expect(execute).toHaveBeenCalledWith(
        expect.stringContaining("INSERT INTO stock_movements"),
        expect.arrayContaining([
          movementId,
          "ADJUSTMENT_IN",
          "5.00",
          "20.00",
          "25.00",
          "Physical inventory audit batch",
        ]),
      );

      // Verify UPDATE on products
      expect(execute).toHaveBeenCalledWith(
        expect.stringContaining("UPDATE products"),
        expect.arrayContaining([
          "25.00", // new stock quantity: 20 + 5
        ]),
      );
    });

    it("records an ADJUSTMENT_OUT and consumes current weighted-average carrying cost", async () => {
      const movementId = await repository.recordAdjustment(
        "store-1",
        "user-1",
        {
          productId: "prod-1",
          type: "ADJUSTMENT_OUT",
          quantity: "4.00",
          reason: "DAMAGE",
          unitCost: null,
          description: "Damaged water leak write-off",
        },
      );

      expect(typeof movementId).toBe("string");
      expect(execute).toHaveBeenCalledWith(
        expect.stringContaining("INSERT INTO stock_movements"),
        expect.arrayContaining([
          movementId,
          "ADJUSTMENT_OUT",
          "4.00",
          "20.00",
          "16.00",
          "Damaged water leak write-off",
        ]),
      );
    });

    it("rejects reduction when requested quantity exceeds available stock", async () => {
      await expect(
        repository.recordAdjustment("store-1", "user-1", {
          productId: "prod-1",
          type: "ADJUSTMENT_OUT",
          quantity: "25.00", // available is 20.00
          reason: "DAMAGE",
          unitCost: null,
          description: "Excess reduction",
        }),
      ).rejects.toThrow(/Insufficient stock/);
    });

    it("rejects decimal quantity for whole-unit items", async () => {
      getOptional.mockResolvedValueOnce({
        id: "prod-piece",
        name: "Hammer",
        stock_quantity: "10.00",
        average_cost: "500.000000",
        inventory_value: "5000.00",
        cost_status: "KNOWN",
        allows_fraction: 0,
      });

      await expect(
        repository.recordAdjustment("store-1", "user-1", {
          productId: "prod-piece",
          type: "ADJUSTMENT_IN",
          quantity: "2.5",
          reason: "STOCKTAKE",
          unitCost: "500.00",
          description: "Fractional piece test",
        }),
      ).rejects.toThrow(/does not allow fractional quantities/);
    });
  });

  describe("watchUnitsOfMeasure", () => {
    it("queries active units of measure", (done) => {
      watch.mockReturnValue(of([{ id: "u1", name: "Kilogram", code: "kg" }]));
      repository.watchUnitsOfMeasure().subscribe((units) => {
        expect(units).toHaveLength(1);
        expect(units[0].code).toBe("kg");
        done();
      });
    });
  });

  describe("watchAuditPage and watchAuditSummary", () => {
    it("queries stocktake and non-commercial adjustments", (done) => {
      watch.mockReturnValue(
        of([
          {
            id: "adj-1",
            type: "ADJUSTMENT_OUT",
            reason: "DAMAGE",
            quantity: "2.00",
            quantity_before: "10.00",
            quantity_after: "8.00",
            unit_cost: "50.000000",
            value_change: "-100.00",
            product_id: "prod-1",
            product_name: "Rice",
            unit_code: "kg",
            description: "Water leak damage",
            user_name: "Admin",
            occurred_at: "2026-11-01 10:00:00",
            total_count: 1,
          },
        ]),
      );

      repository
        .watchAuditPage(
          {
            storeId: "store-1",
            filters: DEFAULT_STOCK_ADJUSTMENT_FILTERS,
            range: { from: null, to: null },
          },
          { pageIndex: 0, pageSize: 20 },
        )
        .subscribe((res) => {
          expect(res.total).toBe(1);
          expect(res.items[0].isWriteOff).toBe(true);
          expect(res.items[0].writeOffAmount).toBe("100.00");
          expect(res.items[0].reasonLabel).toBe("Damage / Spoilage");
          done();
        });
    });

    it("summarizes adjustments and groups quantities by unit", (done) => {
      watch.mockReturnValue(
        of([
          {
            total_count: 3,
            unit_id: "u1",
            unit_name: "Kilogram",
            unit_code: "kg",
            quantity_in: "10.00",
            quantity_out: "2.00",
            val_in: "500.00",
            val_write_off: "100.00",
            write_off_count: 1,
            addition_count: 2,
          },
        ]),
      );

      repository
        .watchAuditSummary({
          storeId: "store-1",
          filters: DEFAULT_STOCK_ADJUSTMENT_FILTERS,
          range: { from: null, to: null },
        })
        .subscribe((summary) => {
          expect(summary.totalCount).toBe(3);
          expect(summary.writeOffCount).toBe(1);
          expect(summary.totalWriteOffAmount).toBe("100.00");
          expect(summary.additionCount).toBe(2);
          expect(summary.totalAdditionAmount).toBe("500.00");
          expect(summary.netAdjustedAmount).toBe("400.00");
          expect(summary.quantitiesByUnit[0].netQuantity).toBe("8.00");
          done();
        });
    });
  });
});
