import { TestBed } from "@angular/core/testing";
import { provideRouter } from "@angular/router";
import { of } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { SalesReportRepository } from "../../data/sales-report.repository";
import { SalesReportApiService } from "../../services/sales-report-api.service";
import {
  SalesReportData,
} from "../../models/sales-report.model";
import { SalesReportPage } from "./sales-report.page";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("SalesReportPage", () => {
  const mockReportData: SalesReportData = {
    summary: {
      totalSales: "2500.00",
      cashCollected: "2000.00",
      creditAdded: "500.00",
      discountsGiven: "100.00",
      taxCollected: "450.00",
      salesCount: 1,
    },
    sales: [
      {
        index: 1,
        id: "sale-1",
        invoiceNumber: "INV-100",
        soldAt: new Date("2026-11-05T10:00:00Z"),
        status: "COMPLETED",
        customerName: "Ali",
        cashierName: "Cashier 1",
        amount: "2500.00",
        paid: "2000.00",
        remaining: "500.00",
        saleType: "DEBIT",
        items: [
          {
            id: "item-1",
            pctCode: "0902.4010",
            productName: "Tea Pack",
            quantity: "2",
            unitPrice: "1250.00",
            discountAmount: "50.00",
            taxRate: "18",
            lineTotal: "2450.00",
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

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [SalesReportPage],
      providers: [
        provideRouter([]),
        { provide: SalesReportRepository, useValue: mockRepo },
        { provide: AuthService, useValue: mockAuth },
        { provide: OnlineService, useValue: mockOnline },
        { provide: SalesReportApiService, useValue: mockApi },
        { provide: FileExportService, useValue: mockFileExport },
      ],
    }).compileComponents();
  });

  it("renders report header and summary cards", () => {
    const fixture = TestBed.createComponent(SalesReportPage);
    fixture.detectChanges();

    const element: HTMLElement = fixture.nativeElement;
    expect(element.querySelector(".page-title")?.textContent).toContain(
      "Sales Report & Register",
    );
    expect(element.textContent).toContain("Rs 2500.00");
    expect(element.textContent).toContain("Rs 2000.00");
    expect(element.textContent).toContain("Rs 500.00");
    expect(element.textContent).toContain("Rs 100.00");
    expect(element.textContent).toContain("Rs 450.00");
  });

  it("renders sales table with invoice and expands row on click", () => {
    const fixture = TestBed.createComponent(SalesReportPage);
    fixture.detectChanges();

    const element: HTMLElement = fixture.nativeElement;
    expect(element.textContent).toContain("INV-100");
    expect(element.textContent).toContain("Ali");

    // Click row to expand
    const row = element.querySelector(".sale-row") as HTMLElement;
    row.click();
    fixture.detectChanges();

    expect(element.textContent).toContain("Line Items Breakdown");
    expect(element.textContent).toContain("Tea Pack");
    expect(element.textContent).toContain("0902.4010");
  });
});
