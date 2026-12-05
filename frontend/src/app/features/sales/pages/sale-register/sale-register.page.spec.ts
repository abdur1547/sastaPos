import { signal } from "@angular/core";
import { TestBed } from "@angular/core/testing";
import { provideRouter } from "@angular/router";
import { of } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { SalesReportRepository } from "../../../reports/data/sales-report.repository";
import { SalesReportApiService } from "../../../reports/services/sales-report-api.service";
import { SalesReportData } from "../../../reports/models/sales-report.model";
import { FbrRegistrationService } from "../../../store/fbr-registration.service";
import { SaleRegisterPage } from "./sale-register.page";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("SaleRegisterPage (Unified Sales & Reports)", () => {
  const mockReportData: SalesReportData = {
    summary: {
      totalSales: "3500.00",
      cashCollected: "3000.00",
      creditAdded: "500.00",
      discountsGiven: "150.00",
      taxCollected: "540.00",
      salesCount: 1,
    },
    sales: [
      {
        index: 1,
        id: "sale-101",
        invoiceNumber: "INV-2026-001",
        soldAt: new Date("2026-11-05T11:00:00Z"),
        status: "COMPLETED",
        customerName: "Rashid Store",
        cashierName: "Cashier Bilal",
        amount: "3500.00",
        paid: "3000.00",
        remaining: "500.00",
        saleType: "CREDIT",
        fbrStatus: "FISCAL_ACCEPTED",
        fbrInvoiceId: "FBR-9999",
        items: [
          {
            id: "item-101",
            pctCode: "1006.3010",
            productName: "Basmati Rice 5kg",
            quantity: "1",
            unitPrice: "3500.00",
            discountAmount: "150.00",
            taxRate: "18",
            lineTotal: "3350.00",
          },
        ],
      },
    ],
    refunds: [],
  };

  const mockRepo = {
    watchSalesReport: jest.fn().mockReturnValue(of(mockReportData)),
    watchCashiers: jest.fn().mockReturnValue(of([])),
    watchCustomers: jest.fn().mockReturnValue(of([])),
  };

  const mockAuth = {
    user: jest.fn().mockReturnValue({ id: "user-1", name: "Owner", storeId: "store-1" }),
  };

  const mockOnline = {
    online: jest.fn().mockReturnValue(true),
  };

  const mockApi = {
    downloadSalesReport: jest.fn(),
  };

  const mockFileExport = {
    saveAndNotify: jest.fn().mockResolvedValue("/home/user/Downloads/report.csv"),
  };

  const fbrRegistered = signal(true);

  beforeEach(async () => {
    jest.clearAllMocks();
    fbrRegistered.set(true);
    await TestBed.configureTestingModule({
      imports: [SaleRegisterPage],
      providers: [
        provideRouter([]),
        { provide: SalesReportRepository, useValue: mockRepo },
        { provide: AuthService, useValue: mockAuth },
        { provide: OnlineService, useValue: mockOnline },
        { provide: SalesReportApiService, useValue: mockApi },
        { provide: FileExportService, useValue: mockFileExport },
        {
          provide: FbrRegistrationService,
          useValue: { registered: fbrRegistered },
        },
      ],
    }).compileComponents();
  });

  it("renders header, summary cards, and sales table", () => {
    const fixture = TestBed.createComponent(SaleRegisterPage);
    fixture.detectChanges();

    const element: HTMLElement = fixture.nativeElement;
    expect(element.querySelector(".page-title")?.textContent).toContain(
      "Sales Register & Reports",
    );
    expect(element.textContent).toContain("Rs 3500.00");
    expect(element.textContent).toContain("Rs 3000.00");
    expect(element.textContent).toContain("INV-2026-001");
    expect(element.textContent).toContain("Rashid Store");
    expect(element.textContent).toContain("Cashier Bilal");
    expect(element.textContent).toContain("Fiscal Accepted");
  });

  it("shows Tax Collected only for FBR-registered stores", () => {
    const fixture = TestBed.createComponent(SaleRegisterPage);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;
    expect(element.textContent).toContain("Tax Collected");

    fbrRegistered.set(false);
    fixture.detectChanges();
    expect(element.textContent).not.toContain("Tax Collected");
  });

  it("expands row on click to show line items breakdown", () => {
    const fixture = TestBed.createComponent(SaleRegisterPage);
    fixture.detectChanges();

    const element: HTMLElement = fixture.nativeElement;
    expect(element.textContent).not.toContain("Line Items Breakdown");

    const row = element.querySelector(".sale-row") as HTMLElement;
    row.click();
    fixture.detectChanges();

    expect(element.textContent).toContain("Line Items Breakdown");
    expect(element.textContent).toContain("Basmati Rice 5kg");
    expect(element.textContent).toContain("1006.3010");
  });

  it("exports client CSV using FileExportService", () => {
    const fixture = TestBed.createComponent(SaleRegisterPage);
    fixture.detectChanges();

    const component = fixture.componentInstance;
    (component as unknown as { exportCsvClient(): void }).exportCsvClient();

    expect(mockFileExport.saveAndNotify).toHaveBeenCalledWith(
      expect.objectContaining({
        fileName: expect.stringContaining(".csv"),
        data: expect.any(String),
      }),
    );
  });
});

