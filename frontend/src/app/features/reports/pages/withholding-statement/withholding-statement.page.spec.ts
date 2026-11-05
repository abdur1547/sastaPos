import { ComponentFixture, TestBed } from "@angular/core/testing";
import { of } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { TaxReportsRepository } from "../../data/tax-reports.repository";
import { WithholdingStatementData } from "../../models/tax-reports.model";
import { TaxReportsApiService } from "../../services/tax-reports-api.service";
import { WithholdingStatementPage } from "./withholding-statement.page";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("WithholdingStatementPage", () => {
  let fixture: ComponentFixture<WithholdingStatementPage>;
  let component: WithholdingStatementPage;

  const mockStatementData: WithholdingStatementData = {
    taxPeriod: "2026-10",
    statementType: "ALL",
    storeName: "Test Store",
    storeNtn: "1234567-8",
    storeStrn: "1234567890123",
    rows: [
      {
        serialNumber: 1,
        withholdingType: "Sales Tax Withholding (11th Sched)",
        documentNumber: "INV-001",
        documentDate: "2026-10-15",
        partyType: "CUSTOMER",
        partyName: "Wholesale Dist",
        partyNtnCnic: "2233445-6",
        partyStrn: "17002233445",
        partyRegistrationStatus: "REGISTERED",
        taxableBase: "50000.00",
        taxRate: "2.00",
        taxAmount: "1000.00",
      },
    ],
    summary: {
      totalEntries: 1,
      totalTaxableBase: "50000.00",
      totalSalesTaxWithheld: "1000.00",
      totalIncomeTaxWithheld: "0.00",
      grandTotalWithheld: "1000.00",
    },
  };

  const mockRepo = {
    watchWithholdingStatement: jest.fn().mockReturnValue(of(mockStatementData)),
  };

  const mockApi = {
    downloadWithholdingStatement: jest
      .fn()
      .mockReturnValue(of(new Blob(["csv"]))),
  };

  const mockExport = {
    saveAndNotify: jest
      .fn()
      .mockResolvedValue("/tmp/withholding-statement.csv"),
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [WithholdingStatementPage],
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

    fixture = TestBed.createComponent(WithholdingStatementPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it("renders Withholding Statement page with summary cards and rows", () => {
    expect(component).toBeTruthy();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector(".page-title")?.textContent).toContain(
      "Withholding Tax Statement",
    );
    expect(compiled.textContent).toContain("Wholesale Dist");
    expect(compiled.textContent).toContain("Rs 1000.00");
  });

  it("triggers server CSV download when online", () => {
    component["exportCsvServer"]();
    expect(mockApi.downloadWithholdingStatement).toHaveBeenCalled();
  });

  it("updates type filter and triggers repository query", () => {
    component["setTypeFilter"]("SALES_TAX");
    expect(component["selectedType"]()).toBe("SALES_TAX");
  });
});

