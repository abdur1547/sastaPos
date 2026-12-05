import { TestBed } from "@angular/core/testing";
import { firstValueFrom, of } from "rxjs";

import { DatabaseService } from "../../../core/database/database.service";
import {
  DEFAULT_SALE_REGISTER_FILTERS,
  DEFAULT_SALE_SORT,
} from "../models/sale-register.model";
import {
  RegisterQuery,
  SaleRegisterRepository,
} from "./sale-register.repository";

jest.mock("../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

const BASE_QUERY: RegisterQuery = {
  storeId: "store",
  filters: DEFAULT_SALE_REGISTER_FILTERS,
  range: { from: "2026-01-01 00:00:00", to: "2026-01-02 00:00:00" },
};

function placeholders(sql: string): number {
  return sql.match(/\?/g)?.length ?? 0;
}

describe("SaleRegisterRepository", () => {
  const watch = jest.fn();
  let repository: SaleRegisterRepository;

  beforeEach(() => {
    watch.mockReset().mockReturnValue(of([]));
    TestBed.configureTestingModule({
      providers: [{ provide: DatabaseService, useValue: { watch } }],
    });
    repository = TestBed.inject(SaleRegisterRepository);
  });

  it("lists only posted sales in the period, newest first, and binds every placeholder", () => {
    repository
      .watchPage(BASE_QUERY, DEFAULT_SALE_SORT, { pageIndex: 2, pageSize: 25 })
      .subscribe();

    const [sql, parameters] = watch.mock.calls[0];
    expect(sql).toContain("s.status IN ('COMPLETED', 'VOIDED')");
    expect(sql).toContain("datetime(s.sold_at) >= ?");
    expect(sql).toContain("datetime(s.sold_at) < ?");
    expect(sql).toContain("ORDER BY datetime(s.sold_at) DESC, s.id DESC");
    expect(placeholders(sql)).toBe(parameters.length);
    expect(parameters.slice(-2)).toEqual([25, 50]);
  });

  it("combines every filter with an escaped search", () => {
    repository
      .watchPage(
        {
          storeId: "store",
          range: { from: null, to: null },
          filters: {
            ...DEFAULT_SALE_REGISTER_FILTERS,
            search: "INV_1",
            status: "VOIDED",
            saleType: "CREDIT",
            paymentMethod: "BANK",
            cashierId: "cashier",
            outstandingOnly: true,
          },
        },
        { field: "invoiceNumber", direction: "asc" },
        { pageIndex: 0, pageSize: 10 },
      )
      .subscribe();

    const [sql, parameters] = watch.mock.calls[0];
    expect(sql).not.toContain("datetime(s.sold_at) >=");
    expect(sql).toContain("s.status = ?");
    expect(sql).toContain("c.phone_number LIKE ?");
    expect(sql).toContain("p.method = ?");
    expect(sql).toContain("s.user_id = ?");
    expect(sql).toContain("CAST(s.remaining AS REAL) > 0");
    expect(sql).toContain(
      "ORDER BY length(s.invoice_number) ASC, s.invoice_number COLLATE NOCASE ASC",
    );
    expect(placeholders(sql)).toBe(parameters.length);
    expect(parameters).toEqual(
      expect.arrayContaining([
        "VOIDED",
        "%INV\\_1%",
        "CREDIT",
        "BANK",
        "cashier",
      ]),
    );
  });

  it("only looks up FBR status for sales recorded while reporting was on", () => {
    repository
      .watchPage(BASE_QUERY, DEFAULT_SALE_SORT, { pageIndex: 0, pageSize: 25 })
      .subscribe();

    const [sql] = watch.mock.calls[0];
    expect(sql).toContain(
      "LEFT JOIN fbr_reporting_intents fi ON fi.sale_id = s.id AND fi.source_kind = 'SALE' AND fi.reporting_enabled = 1",
    );
  });

  it("maps rows into list items", async () => {
    watch.mockReturnValue(
      of([
        {
          id: "s1",
          invoice_number: "INV-1",
          sold_at: "2026-01-01 10:00:00",
          status: "COMPLETED",
          sale_type: "CREDIT",
          total_amount: "100",
          total_paid: 40,
          remaining: "60.00",
          customer_id: "c1",
          customer_name: "Ali",
          cashier_name: "Sara",
          item_count: 3,
          payment_methods: "CASH,BANK",
          total_count: 7,
          fbr_document_state: "ACCEPTED",
          fbr_invoice_id: "FBR-INV-999",
          fbr_intent_id: "intent-1",
        },
      ]),
    );

    const page = await firstValueFrom(
      repository.watchPage(BASE_QUERY, DEFAULT_SALE_SORT, {
        pageIndex: 0,
        pageSize: 25,
      }),
    );

    expect(page.total).toBe(7);
    expect(page.items[0]).toEqual(
      expect.objectContaining({
        invoiceNumber: "INV-1",
        soldAt: new Date("2026-01-01T10:00:00Z"),
        customer: { id: "c1", name: "Ali" },
        totalAmount: "100.00",
        totalPaid: "40.00",
        remaining: "60.00",
        itemCount: 3,
        paymentMethods: ["BANK", "CASH"],
        fbrStatus: "FISCAL_ACCEPTED",
        fbrInvoiceId: "FBR-INV-999",
      }),
    );
  });

  it("maps Needs Attention and Pending Upload cached status pills correctly", async () => {
    watch.mockReturnValue(
      of([
        {
          id: "s2",
          invoice_number: "INV-2",
          sold_at: "2026-01-01 11:00:00",
          status: "COMPLETED",
          sale_type: "DEBIT",
          total_amount: "50",
          total_paid: "50",
          remaining: "0.00",
          customer_id: null,
          cashier_name: "Sara",
          item_count: 1,
          payment_methods: "CASH",
          total_count: 2,
          fbr_document_state: "NEEDS_ATTENTION",
          fbr_invoice_id: null,
          fbr_intent_id: "intent-2",
        },
        {
          id: "s3",
          invoice_number: "INV-3",
          sold_at: "2026-01-01 12:00:00",
          status: "COMPLETED",
          sale_type: "DEBIT",
          total_amount: "80",
          total_paid: "80",
          remaining: "0.00",
          customer_id: null,
          cashier_name: "Sara",
          item_count: 2,
          payment_methods: "CASH",
          total_count: 2,
          fbr_document_state: null,
          fbr_invoice_id: null,
          fbr_intent_id: "intent-3",
        },
      ]),
    );

    const page = await firstValueFrom(
      repository.watchPage(BASE_QUERY, DEFAULT_SALE_SORT, {
        pageIndex: 0,
        pageSize: 25,
      }),
    );

    expect(page.items[0].fbrStatus).toBe("NEEDS_ATTENTION");
    expect(page.items[1].fbrStatus).toBe("PENDING_UPLOAD");
  });

  it("summarises completed sales and reports voids separately", async () => {
    watch.mockReturnValue(
      of([
        {
          sale_count: 3,
          net_sales: "100.00",
          collected: "70.00",
          outstanding: "30.00",
          voided_count: 1,
          voided_amount: "25.00",
        },
      ]),
    );

    const summary = await firstValueFrom(repository.watchSummary(BASE_QUERY));

    const [sql, parameters] = watch.mock.calls[0];
    expect(placeholders(sql)).toBe(parameters.length);
    expect(summary).toEqual({
      saleCount: 3,
      netSales: "100.00",
      collected: "70.00",
      outstanding: "30.00",
      averageSale: "33.33",
      voidedCount: 1,
      voidedAmount: "25.00",
    });
  });
});
