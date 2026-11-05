import { ComponentFixture, TestBed } from "@angular/core/testing";
import { of } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { TaxReportsRepository } from "../../data/tax-reports.repository";
import { AnnexureAReportData } from "../../models/tax-reports.model";
import { TaxReportsApiService } from "../../services/tax-reports-api.service";
import { AnnexureAPage } from "./annexure-a.page";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("AnnexureAPage", () => {
  let fixture: ComponentFixture<AnnexureAPage>;
  let component: AnnexureAPage;

  const mockReportData: AnnexureAReportData = {
    taxPeriod: "2026-10",
    storeName: "Test Store",
    storeNtn: "1234567-8",
    storeStrn: "1234567890123",
    rows: [
      {
        supplierRegistrationStatus: "REGISTERED",
        supplierNtn: "1234567-8",
        supplierStrn: "1234567890123",
        supplierName: "Supplier Co",
        supplierInvoiceNumber: "SUP-001",
        invoiceDate: "2026-10-10",
        pctCode: "5201.0010",
        taxRate: "18.00",
        purchaseValue: "50000.00",
        salesTaxPaid: "9000.00",
        admissibilityStatus: "Admissible",
        inadmissibleReason: "—",
        recoverableInputTax: "9000.00",
      },
    ],
    summary: {
      totalPurchaseValue: "50000.00",
      totalInputTaxPaid: "9000.00",
      totalAdmissibleInputTax: "9000.00",
      totalInadmissibleInputTax: "0.00",
      inadmissibleByReason: {},
    },
  };

  const mockRepo = {
    watchAnnexureA: jest.fn().mockReturnValue(of(mockReportData)),
  };

  const mockApi = {
    downloadAnnexureA: jest.fn().mockReturnValue(of(new Blob(["csv"]))),
  };

  const mockExport = {
    saveAndNotify: jest.fn().mockResolvedValue("/tmp/annexure-a.csv"),
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AnnexureAPage],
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

    fixture = TestBed.createComponent(AnnexureAPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it("renders Annexure A page with summary cards and rows", () => {
    expect(component).toBeTruthy();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector(".page-title")?.textContent).toContain(
      "FBR Annexure A — Purchase Tax Register",
    );
    expect(compiled.textContent).toContain("Supplier Co");
    expect(compiled.textContent).toContain("Rs 9000.00");
  });

  it("triggers server CSV download when online", () => {
    component["exportCsvServer"]();
    expect(mockApi.downloadAnnexureA).toHaveBeenCalled();
  });

  it("triggers client CSV download directly", () => {
    component["exportCsvClient"]();
    expect(mockExport.saveAndNotify).toHaveBeenCalled();
  });
});

