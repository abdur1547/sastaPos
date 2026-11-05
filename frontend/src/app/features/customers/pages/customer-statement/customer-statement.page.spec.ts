import { TestBed } from "@angular/core/testing";
import {
  ActivatedRoute,
  convertToParamMap,
  provideRouter,
} from "@angular/router";
import { of } from "rxjs";

import { CustomerService } from "../../customer.service";
import { Customer } from "../../customer.model";
import { CustomerStatementData } from "../../customer-statement.model";
import { CustomerStatementApiService } from "../../customer-statement-api.service";
import { OnlineService } from "../../../../core/network/online.service";
import { CustomerStatementPage } from "./customer-statement.page";

jest.mock("../../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("CustomerStatementPage", () => {
  const customer: Customer = {
    id: "cust-1",
    name: "Tariq Mahmood",
    phoneNumber: "03211234567",
    ntn: "7654321",
    status: "ACTIVE",
    accountBalance: "5000.00",
    storeId: "store-1",
    dateCreated: "",
    lastUpdated: "",
  };

  const statementData: CustomerStatementData = {
    summary: {
      openingBalance: "1000.00",
      closingBalance: "5000.00",
      totalDebits: "6000.00",
      totalCredits: "2000.00",
      netChange: "4000.00",
      balanceCallout: "Customer owes you Rs 5000.00",
    },
    entries: [
      {
        id: "e-1",
        occurredAt: new Date("2026-11-05T10:00:00Z"),
        type: "SALE",
        referenceNumber: "INV-500",
        description: "Sale INV-500",
        debit: "6000.00",
        credit: null,
        runningBalance: "7000.00",
        voided: false,
      },
      {
        id: "e-2",
        occurredAt: new Date("2026-11-05T11:00:00Z"),
        type: "PAYMENT",
        referenceNumber: "REC-99",
        description: "Cash Receipt",
        debit: null,
        credit: "2000.00",
        runningBalance: "5000.00",
        voided: false,
      },
    ],
  };

  const mockCustomerService = {
    watchById: jest.fn().mockReturnValue(of(customer)),
    watchStatement: jest.fn().mockReturnValue(of(statementData)),
  };

  const mockOnlineService = {
    online: jest.fn().mockReturnValue(true),
  };

  const mockApiService = {
    downloadStatement: jest.fn(),
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CustomerStatementPage],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            paramMap: of(convertToParamMap({ id: "cust-1" })),
          },
        },
        { provide: CustomerService, useValue: mockCustomerService },
        { provide: OnlineService, useValue: mockOnlineService },
        { provide: CustomerStatementApiService, useValue: mockApiService },
      ],
    }).compileComponents();
  });

  it("renders customer details and plain-language balance callout", () => {
    const fixture = TestBed.createComponent(CustomerStatementPage);
    fixture.detectChanges();

    const element: HTMLElement = fixture.nativeElement;
    expect(element.textContent).toContain("Tariq Mahmood");
    expect(element.textContent).toContain("Customer owes you Rs 5000.00");
    expect(element.textContent).toContain("Rs 1000.00");
    expect(element.textContent).toContain("Rs 6000.00");
    expect(element.textContent).toContain("Rs 2000.00");
    expect(element.textContent).toContain("Rs 5000.00");
  });

  it("renders chronological statement transactions", () => {
    const fixture = TestBed.createComponent(CustomerStatementPage);
    fixture.detectChanges();

    const element: HTMLElement = fixture.nativeElement;
    expect(element.textContent).toContain("INV-500");
    expect(element.textContent).toContain("REC-99");
    expect(element.textContent).toContain("Cash Receipt");
  });
});
