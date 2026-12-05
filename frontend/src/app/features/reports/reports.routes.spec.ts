import { TestBed } from "@angular/core/testing";
import { provideRouter, Router } from "@angular/router";
import { RouterTestingHarness } from "@angular/router/testing";
import { of } from "rxjs";

import { AuthService } from "../../core/auth/auth.service";
import { FileExportService } from "../../core/export/file-export.service";
import { OnlineService } from "../../core/network/online.service";
import { TaxReportsRepository } from "./data/tax-reports.repository";
import { REPORT_ROUTES } from "./reports.routes";
import { TaxReportsApiService } from "./services/tax-reports-api.service";
import { InventoryService } from "../inventory/inventory.service";
import { InventoryApiService } from "../inventory/services/inventory-api.service";
import { EMPTY_INVENTORY_SUMMARY } from "../inventory/models/inventory.model";
import { FbrRegistrationService } from "../store/fbr-registration.service";

jest.mock("../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("REPORT_ROUTES", () => {
  let fbrRegistered: boolean;

  beforeEach(() => {
    fbrRegistered = true;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: "reports", children: REPORT_ROUTES },
          { path: "sell", children: [] },
        ]),
        {
          provide: FbrRegistrationService,
          useValue: { whenKnown: () => of(fbrRegistered) },
        },
        {
          provide: AuthService,
          useValue: {
            user: () => ({ storeId: "store-1", name: "Owner" }),
          },
        },
        {
          provide: OnlineService,
          useValue: { online: () => true },
        },
        {
          provide: TaxReportsRepository,
          useValue: {
            watchAnnexureC: jest.fn().mockReturnValue(
              of({
                taxPeriod: "2026-10",
                storeName: "",
                storeNtn: "",
                storeStrn: "",
                rows: [],
                summary: {
                  totalRegisteredTaxableValue: "0.00",
                  totalRegisteredSalesTax: "0.00",
                  totalUnregisteredTaxableValue: "0.00",
                  totalUnregisteredSalesTax: "0.00",
                  totalUnregisteredFurtherTax: "0.00",
                  totalThirdScheduleTaxableValue: "0.00",
                  totalThirdScheduleSalesTax: "0.00",
                  totalExemptZeroRatedTaxableValue: "0.00",
                  totalOutputSalesTaxPayable: "0.00",
                  totalFurtherTaxPayable: "0.00",
                },
              }),
            ),
            watchTaxSummary: jest.fn().mockReturnValue(
              of({
                taxPeriod: "2026-10",
                storeStrn: "",
                taxpayerCategory: "INDIVIDUAL",
                totalOutputTax: "0.00",
                totalEligibleInputTax: "0.00",
                section8bCapPercentage: "90.00",
                maxAllowableInputTax: "0.00",
                inputTaxCarriedForward: "0.00",
                netSalesTaxPayable: "0.00",
                furtherTaxPayable: "0.00",
                salesTaxWithheldByBuyers: "0.00",
                netPayableToFBR: "0.00",
              }),
            ),
            watchWithholdingStatement: jest.fn().mockReturnValue(
              of({
                taxPeriod: "2026-10",
                statementType: "ALL",
                storeName: "",
                storeNtn: "",
                storeStrn: "",
                rows: [],
                summary: {
                  totalEntries: 0,
                  totalTaxableBase: "0.00",
                  totalSalesTaxWithheld: "0.00",
                  totalIncomeTaxWithheld: "0.00",
                  grandTotalWithheld: "0.00",
                },
              }),
            ),
            watchAnnexureA: jest.fn().mockReturnValue(
              of({
                taxPeriod: "2026-10",
                storeName: "",
                storeNtn: "",
                storeStrn: "",
                rows: [],
                summary: {
                  totalPurchaseValue: "0.00",
                  totalInputTaxPaid: "0.00",
                  totalAdmissibleInputTax: "0.00",
                  totalInadmissibleInputTax: "0.00",
                  inadmissibleByReason: {},
                },
              }),
            ),
          },
        },
        {
          provide: TaxReportsApiService,
          useValue: {
            downloadAnnexureC: jest.fn(),
            downloadAnnexureA: jest.fn(),
            getTaxSummary: jest.fn(),
            downloadWithholdingStatement: jest.fn(),
          },
        },
        {
          provide: FileExportService,
          useValue: { saveAndNotify: jest.fn() },
        },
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
          provide: InventoryApiService,
          useValue: {
            downloadInventoryReport: jest.fn(),
          },
        },
      ],
    });
  });

  it("navigates to inventory report", async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl("/reports/inventory");
    expect(TestBed.inject(Router).url).toBe("/reports/inventory");
  });

  it("redirects stocktake audit to inventory report with audit view", async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl("/reports/stocktake-audit");
    expect(TestBed.inject(Router).url).toBe("/reports/inventory?view=audit");
  });

  it("navigates to annexure-c", async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl("/reports/annexure-c");
    expect(TestBed.inject(Router).url).toBe("/reports/annexure-c");
  });

  it("navigates to tax-summary", async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl("/reports/tax-summary");
    expect(TestBed.inject(Router).url).toBe("/reports/tax-summary");
  });

  it("navigates to withholding-statement", async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl("/reports/withholding-statement");
    expect(TestBed.inject(Router).url).toBe("/reports/withholding-statement");
  });

  it("navigates to annexure-a", async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl("/reports/annexure-a");
    expect(TestBed.inject(Router).url).toBe("/reports/annexure-a");
  });

  it.each(["annexure-c", "tax-summary", "withholding-statement", "annexure-a"])(
    "redirects %s to sell when the store is not FBR registered",
    async (path) => {
      fbrRegistered = false;
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl(`/reports/${path}`);
      expect(TestBed.inject(Router).url).toBe("/sell");
    },
  );
});
