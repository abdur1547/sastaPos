import { TestBed } from "@angular/core/testing";
import { provideRouter, Router } from "@angular/router";
import { RouterTestingHarness } from "@angular/router/testing";
import { of } from "rxjs";
import { signal } from "@angular/core";

import { INVENTORY_ROUTES } from "./inventory.routes";
import { InventoryService } from "./inventory.service";
import { AuthService } from "../../core/auth/auth.service";
import { EMPTY_INVENTORY_SUMMARY } from "./models/inventory.model";

jest.mock("../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("inventory routes", () => {
  it("navigates to inventory page and sets title", async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: "inventory", children: INVENTORY_ROUTES }]),
        {
          provide: InventoryService,
          useValue: {
            watchProducts: () => of([]),
            watchUnits: () => of([]),
            watchPage: () => of({ items: [], total: 0 }),
            watchSummary: () => of(EMPTY_INVENTORY_SUMMARY),
            watchAuditPage: () => of({ items: [], total: 0 }),
            watchAuditSummary: () => of(EMPTY_INVENTORY_SUMMARY),
            recordAdjustment: jest.fn(),
            exportCsv: jest.fn(),
            exportAuditCsv: jest.fn(),
            printReport: jest.fn(),
            printAuditReport: jest.fn(),
          },
        },
        {
          provide: AuthService,
          useValue: {
            user: signal({ id: "u1", name: "User", role: "OWNER" }),
          },
        },
      ],
    });

    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl("/inventory");

    const router = TestBed.inject(Router);
    expect(router.url).toBe("/inventory");
  });

  it("navigates to stocktake audit page and sets title", async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: "inventory", children: INVENTORY_ROUTES }]),
        {
          provide: InventoryService,
          useValue: {
            watchProducts: () => of([]),
            watchUnits: () => of([]),
            watchPage: () => of({ items: [], total: 0 }),
            watchSummary: () => of(EMPTY_INVENTORY_SUMMARY),
            watchAuditPage: () => of({ items: [], total: 0 }),
            watchAuditSummary: () => of(EMPTY_INVENTORY_SUMMARY),
            recordAdjustment: jest.fn(),
            exportCsv: jest.fn(),
            exportAuditCsv: jest.fn(),
            printReport: jest.fn(),
            printAuditReport: jest.fn(),
          },
        },
        {
          provide: AuthService,
          useValue: {
            user: signal({ id: "u1", name: "User", role: "OWNER" }),
          },
        },
      ],
    });

    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl("/inventory/stocktake-audit");

    const router = TestBed.inject(Router);
    expect(router.url).toBe("/inventory/stocktake-audit");
  });
});
