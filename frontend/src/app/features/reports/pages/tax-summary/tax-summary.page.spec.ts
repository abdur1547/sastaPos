import { ComponentFixture, TestBed } from "@angular/core/testing";
import { of } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { TaxReportsRepository } from "../../data/tax-reports.repository";
import { TaxSummaryData } from "../../models/tax-reports.model";
import { TaxReportsApiService } from "../../services/tax-reports-api.service";
import { TaxSummaryPage } from "./tax-summary.page";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("TaxSummaryPage", () => {
  let fixture: ComponentFixture<TaxSummaryPage>;
  let component: TaxSummaryPage;

  const mockTaxSummary: TaxSummaryData = {
    taxPeriod: "2026-10",
    storeStrn: "1234567890123",
    taxpayerCategory: "INDIVIDUAL",
    totalOutputTax: "180000.00",
    totalEligibleInputTax: "170000.00",
    section8bCapPercentage: "90.00",
    maxAllowableInputTax: "162000.00",
    inputTaxCarriedForward: "8000.00",
    netSalesTaxPayable: "18000.00",
    furtherTaxPayable: "15200.00",
    salesTaxWithheldByBuyers: "3600.00",
    netPayableToFBR: "29600.00",
  };

  const mockRepo = {
    watchTaxSummary: jest.fn().mockReturnValue(of(mockTaxSummary)),
  };

  const mockApi = {
    getTaxSummary: jest.fn().mockReturnValue(of(mockTaxSummary)),
  };

  const mockExport = {
    saveAndNotify: jest.fn().mockResolvedValue("/tmp/tax-summary.json"),
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TaxSummaryPage],
      providers: [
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
        { provide: TaxReportsRepository, useValue: mockRepo },
        { provide: TaxReportsApiService, useValue: mockApi },
        { provide: FileExportService, useValue: mockExport },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(TaxSummaryPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it("renders Tax Summary dashboard with Section 8B calculation cards", () => {
    expect(component).toBeTruthy();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector(".challan-title")?.textContent).toContain(
      "Final FBR Challan Payable",
    );
    expect(compiled.textContent).toContain("29600.00");
    expect(compiled.textContent).toContain("180000.00");
    expect(compiled.textContent).toContain("162000.00");
    expect(compiled.textContent).toContain("8000.00");
  });

  it("triggers JSON export", () => {
    component["exportJson"]();
    expect(mockExport.saveAndNotify).toHaveBeenCalled();
  });

  it("triggers window print when printSummary is clicked", () => {
    const printSpy = jest.spyOn(window, "print").mockImplementation(() => {});
    component["printSummary"]();
    expect(printSpy).toHaveBeenCalled();
    printSpy.mockRestore();
  });
});

