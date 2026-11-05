import { ComponentFixture, TestBed } from "@angular/core/testing";
import { of } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { TaxReportsRepository } from "../../data/tax-reports.repository";
import { AnnexureCReportData } from "../../models/tax-reports.model";
import { TaxReportsApiService } from "../../services/tax-reports-api.service";
import { AnnexureCPage } from "./annexure-c.page";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("AnnexureCPage", () => {
  let fixture: ComponentFixture<AnnexureCPage>;
  let component: AnnexureCPage;

  const mockReportData: AnnexureCReportData = {
    taxPeriod: "2026-10",
    storeName: "Test Store",
    storeNtn: "1234567-8",
    storeStrn: "1234567890123",
    rows: [
      {
        buyerRegistrationStatus: "REGISTERED",
        buyerIdentifier: "1234567-8",
        buyerStrn: "1234567890123",
        buyerName: "Buyer Corp",
        buyerType: "BUSINESS",
        buyerProvince: "PB",
        documentType: "Sale Invoice",
        documentNumber: "INV-001",
        documentDate: "2026-10-15",
        pctCode: "1006.3010",
        saleType: "Standard",
        taxRate: "18.00",
        taxableValue: "1000.00",
        salesTax: "180.00",
        furtherTax: "0.00",
        extraTax: "0.00",
        salesTaxWithheld: "0.00",
        totalInvoiceValue: "1180.00",
      },
    ],
    summary: {
      totalRegisteredTaxableValue: "1000.00",
      totalRegisteredSalesTax: "180.00",
      totalUnregisteredTaxableValue: "0.00",
      totalUnregisteredSalesTax: "0.00",
      totalUnregisteredFurtherTax: "0.00",
      totalThirdScheduleTaxableValue: "0.00",
      totalThirdScheduleSalesTax: "0.00",
      totalExemptZeroRatedTaxableValue: "0.00",
      totalOutputSalesTaxPayable: "180.00",
      totalFurtherTaxPayable: "0.00",
    },
  };

  const mockRepo = {
    watchAnnexureC: jest.fn().mockReturnValue(of(mockReportData)),
  };

  const mockApi = {
    downloadAnnexureC: jest.fn().mockReturnValue(of(new Blob(["csv"]))),
  };

  const mockExport = {
    saveAndNotify: jest.fn().mockResolvedValue("/tmp/annexure-c.csv"),
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AnnexureCPage],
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

    fixture = TestBed.createComponent(AnnexureCPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it("renders Annexure C page with summary cards and rows", () => {
    expect(component).toBeTruthy();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector(".page-title")?.textContent).toContain(
      "FBR Annexure C — Sales Tax Register",
    );
    expect(compiled.textContent).toContain("Buyer Corp");
    expect(compiled.textContent).toContain("Rs 180.00");
  });

  it("triggers server CSV download when online", () => {
    component["exportCsvServer"]();
    expect(mockApi.downloadAnnexureC).toHaveBeenCalled();
  });

  it("triggers client CSV download directly", () => {
    component["exportCsvClient"]();
    expect(mockExport.saveAndNotify).toHaveBeenCalled();
  });
});

