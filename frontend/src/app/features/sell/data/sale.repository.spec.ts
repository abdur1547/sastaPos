import { TestBed } from "@angular/core/testing";

import {
  DatabaseExecutor,
  DatabaseService,
} from "../../../core/database/database.service";
import { BusinessSettings } from "../../store/store.model";
import { StoreRepository } from "../../store/store.repository";
import { SaleRequest } from "../models/sale.model";
import { SellProduct } from "../models/sell.model";
import { SaleConflictError } from "../sell.errors";
import {
  SaleRepository,
  fiscalReportingGate,
  localInvoiceDate,
} from "./sale.repository";
import { SellCatalogRepository } from "./sell-catalog.repository";
import { OnlineService } from "../../../core/network/online.service";
import { signal } from "@angular/core";

jest.mock("../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

describe("SaleRepository invoice allocation", () => {
  const context = { storeId: "store-a", userId: "user-a" };
  const online = signal(true);
  const product: SellProduct = {
    id: "product-a",
    name: "Widget",
    sku: null,
    barcode: null,
    unitPrice: "100.00",
    stockQuantity: "10.00",
    allowsFraction: false,
    unitName: "pcs",
    taxClassification: "EXEMPT",
    taxRate: "0.0000",
  };
  const settings: BusinessSettings = {
    id: "settings-a",
    invoicePrefix: "INV-",
    invoiceNumberStart: 100,
    nextInvoiceNumber: 123,
    receiptFooter: "",
    dateCreated: "2026-10-10T10:00:00Z",
    lastUpdated: "2026-10-10T10:00:00Z",
  };
  const request: SaleRequest = {
    saleId: null,
    saleType: "DEBIT",
    customerId: null,
    discount: "0.00",
    saleStatus: "COMPLETED",
    description: null,
    saleItems: [
      { productId: product.id, quantity: "1.00", itemTotal: "100.00" },
    ],
    payments: [
      {
        amount: "100.00",
        method: "CASH",
        referenceNumber: null,
        description: null,
      },
    ],
    totalItems: 1,
    totalPrice: "100.00",
    totalPaidPrice: "100.00",
  };
  const execute = jest.fn();
  const getOptional = jest.fn();
  const get = jest.fn();
  const findSettings = jest.fn();
  let transaction: DatabaseExecutor;
  let repository: SaleRepository;
  let consoleSpy: jest.SpyInstance;

  beforeEach(() => {
    online.set(true);
    consoleSpy = jest.spyOn(console, "error").mockImplementation();
    execute.mockReset().mockResolvedValue({ rows: [], rowsAffected: 1 });
    getOptional.mockReset().mockResolvedValue(null);
    get.mockReset().mockResolvedValue({ status: "ACTIVE" });
    findSettings.mockReset().mockResolvedValue(settings);
    transaction = { execute, getOptional, get, getAll: jest.fn() };
    TestBed.configureTestingModule({
      providers: [
        { provide: OnlineService, useValue: { online } },
        {
          provide: DatabaseService,
          useValue: {
            writeTransaction: <Result>(
              operation: (tx: DatabaseExecutor) => Promise<Result>,
            ) => operation(transaction),
          },
        },
        {
          provide: SellCatalogRepository,
          useValue: {
            findProductsByIds: jest.fn().mockResolvedValue([product]),
          },
        },
        { provide: StoreRepository, useValue: { findSettings } },
      ],
    });
    repository = TestBed.inject(SaleRepository);
  });

  afterEach(() => {
    consoleSpy.mockRestore();
  });

  it("uses the current store's settings in the sale transaction", async () => {
    await expect(repository.submit(request, context)).resolves.toMatchObject({
      invoiceNumber: "INV-123",
      status: "COMPLETED",
    });

    expect(findSettings).toHaveBeenCalledWith(context.storeId, transaction);
    expect(execute.mock.calls[0]).toEqual([
      expect.stringContaining("UPDATE business_settings"),
      [124, expect.any(String), settings.id],
    ]);
    expect(execute).toHaveBeenCalledWith(
      expect.stringContaining("INSERT INTO sales"),
      expect.arrayContaining(["INV-123", context.storeId, context.userId]),
    );
  });

  it("accepts an empty invoice prefix", async () => {
    findSettings.mockResolvedValue({ ...settings, invoicePrefix: "" });
    await expect(repository.submit(request, context)).resolves.toMatchObject({
      invoiceNumber: "123",
    });
  });

  it.each(["COMPLETED", "IN_PROGRESS"] as const)(
    "stores a late-evening %s sale as the current UTC instant",
    async (saleStatus) => {
      const now = new Date("2026-10-13T23:30:00+05:00");
      jest.useFakeTimers().setSystemTime(now);
      try {
        await repository.submit(
          {
            ...request,
            saleStatus,
            payments: saleStatus === "COMPLETED" ? request.payments : [],
            totalPaidPrice: saleStatus === "COMPLETED" ? "100.00" : "0.00",
          },
          context,
        );
        const saleWrite = execute.mock.calls.find(([sql]) =>
          sql.includes("INSERT INTO sales"),
        );
        expect(saleWrite?.[1][9]).toBe("2026-10-13T18:30:00.000Z");
        expect(saleWrite?.[1].slice(17)).toEqual([
          "2026-10-13T18:30:00.000Z",
          "2026-10-13T18:30:00.000Z",
        ]);
      } finally {
        jest.useRealTimers();
      }
    },
  );

  it.each([
    ["DEBIT", ["100.00"], "0.00", "25.00"],
    ["DEBIT", ["40.00", "60.00"], "0.00", "25.00"],
    ["CREDIT", ["40.00"], "60.00", "85.00"],
    ["CREDIT", [], "100.00", "125.00"],
  ] as const)(
    "links %s sale debit and all payment credits to the same sale (%s)",
    async (saleType, amounts, remaining, expectedBalance) => {
      getOptional.mockResolvedValue({
        id: "customer-a",
        status: "ACTIVE",
        account_balance: "25.00",
      });
      const receipt = await repository.submit(
        {
          ...request,
          customerId: "customer-a",
          saleType,
          payments: amounts.map((amount) => ({
            ...request.payments[0],
            amount,
          })),
          totalPaidPrice:
            remaining === "0.00" ? "100.00" : (amounts[0] ?? "0.00"),
        },
        context,
      );

      const entries = execute.mock.calls.filter(([sql]) =>
        sql.includes("INSERT INTO ledger_entries"),
      );
      expect(entries).toHaveLength(1 + amounts.length);
      for (const [, parameters] of entries) {
        expect(parameters[4]).toBe("INV-123");
        expect(parameters[6]).toBe("customer-a");
        expect(parameters[7]).toBe(receipt.id);
      }
      expect(entries[0][1].slice(1, 4)).toEqual(["DEBIT", "100.00", "SALE"]);
      amounts.forEach((amount, index) => {
        expect(entries[index + 1][1].slice(1, 4)).toEqual([
          "CREDIT",
          amount,
          "PAYMENT",
        ]);
      });
      expect(receipt.remaining).toBe(remaining);
      expect(execute).toHaveBeenCalledWith(
        expect.stringContaining("UPDATE customers SET account_balance"),
        [expectedBalance, expect.any(String), "customer-a"],
      );
    },
  );

  it("does not write customer ledger entries for an anonymous sale", async () => {
    await repository.submit(request, context);
    expect(execute).not.toHaveBeenCalledWith(
      expect.stringContaining("INSERT INTO ledger_entries"),
      expect.anything(),
    );
  });

  it("captures the receipt through the native view in the same sale transaction, after all writes", async () => {
    const receipt = await repository.submit(request, context);
    expect(execute.mock.calls.at(-1)).toEqual([
      "INSERT INTO receipt_commits (sale_id, hold_for_fbr) VALUES (?, ?)",
      [receipt.id, 0],
    ]);
    expect(receipt.awaitingFbr).toBe(false);
  });

  it("propagates receipt persistence failure so the sale transaction rolls back", async () => {
    execute.mockImplementation(async (sql: string) => {
      if (sql.includes("receipt_commits")) {
        throw new Error("Receipt storage failed");
      }
      return { rows: [], rowsAffected: 1 };
    });
    await expect(repository.submit(request, context)).rejects.toThrow(
      "Receipt storage failed",
    );
  });

  it("allows the last counter that can still be incremented within a backend integer", async () => {
    findSettings.mockResolvedValue({
      ...settings,
      nextInvoiceNumber: 2_147_483_646,
    });

    await expect(repository.submit(request, context)).resolves.toMatchObject({
      invoiceNumber: "INV-2147483646",
    });
    expect(execute.mock.calls[0][1]).toEqual([
      2_147_483_647,
      expect.any(String),
      settings.id,
    ]);
  });

  it("blocks completion without synced settings before writing anything", async () => {
    findSettings.mockResolvedValue(null);

    await expect(repository.submit(request, context)).rejects.toThrow(
      "Store settings have not synced yet",
    );
    expect(execute).not.toHaveBeenCalled();
  });

  it.each([null, 0, 99, 123.5, Number.NaN, 2_147_483_647])(
    "rejects invalid or exhausted next invoice number %s",
    async (nextInvoiceNumber) => {
      findSettings.mockResolvedValue({ ...settings, nextInvoiceNumber });

      await expect(repository.submit(request, context)).rejects.toBeInstanceOf(
        SaleConflictError,
      );
      expect(execute).not.toHaveBeenCalled();
    },
  );

  it("propagates incomplete settings without writing a sale", async () => {
    findSettings.mockRejectedValue(
      new Error("Synced store settings are incomplete."),
    );

    await expect(repository.submit(request, context)).rejects.toThrow(
      "Synced store settings are incomplete.",
    );
    expect(execute).not.toHaveBeenCalled();
  });

  it("can save a draft before invoice settings have synced", async () => {
    findSettings.mockResolvedValue(null);

    await expect(
      repository.submit(
        {
          ...request,
          saleStatus: "IN_PROGRESS",
          payments: [],
          totalPaidPrice: "0.00",
        },
        context,
      ),
    ).resolves.toMatchObject({
      invoiceNumber: expect.stringMatching(/^DRAFT-/),
      status: "IN_PROGRESS",
    });
    expect(findSettings).not.toHaveBeenCalled();
    expect(execute).not.toHaveBeenCalledWith(
      expect.stringContaining("UPDATE business_settings"),
      expect.anything(),
    );
    expect(execute).not.toHaveBeenCalledWith(
      expect.stringContaining("receipt_commits"),
      expect.anything(),
    );
  });

  it("issues a real invoice when finalising a draft", async () => {
    getOptional.mockResolvedValue({ status: "IN_PROGRESS" });

    await expect(
      repository.submit({ ...request, saleId: "draft-a" }, context),
    ).resolves.toMatchObject({ id: "draft-a", invoiceNumber: "INV-123" });
    expect(findSettings).toHaveBeenCalledWith(context.storeId, transaction);
    expect(execute).toHaveBeenCalledWith(
      expect.stringContaining("UPDATE sales SET invoice_number"),
      expect.arrayContaining(["INV-123", "draft-a"]),
    );
  });

  describe("FBR reporting record (fbr_reporting_intents)", () => {
    const registeredStore = {
      id: context.storeId,
      name: "Al-Madina Traders",
      ntn: "1234567-8",
      strn: "1234567890123",
      sales_tax_registration_status: "REGISTERED",
      taxpayer_category: "INDIVIDUAL",
      seller_province_code: "SD",
      currency_code: "PKR",
      address: "Shop 7, Saddar, Karachi",
      timezone: "Asia/Karachi",
      fbr_registered: 1,
      fbr_reporting_enabled: 1,
      fbr_environment: "PRODUCTION",
    };
    const taxedProduct: SellProduct = {
      ...product,
      id: "product-taxed",
      name: "Cooking Oil 1L",
      pctCode: "1517.10.90",
      unitPrice: "118.00",
      fbrUom: "Liter",
      taxClassification: "STANDARD_RATED",
      taxRate: "18.0000",
    };
    const taxedRequest: SaleRequest = {
      ...request,
      saleItems: [
        { productId: taxedProduct.id, quantity: "2.00", itemTotal: "236.00" },
      ],
      discount: "10.00",
      payments: [{ ...request.payments[0], amount: "226.00" }],
      totalPrice: "226.00",
      totalPaidPrice: "226.00",
    };

    function storeReturns(store: Record<string, unknown> | null) {
      getOptional.mockImplementation(async (sql: string) => {
        if (sql.includes("FROM stores")) {
          return store;
        }
        if (sql.includes("FROM pos_info")) {
          return { pos_id: "POS-TERMINAL-01" };
        }
        return null;
      });
    }

    function intentWrite() {
      const call = execute.mock.calls.find(([sql]) =>
        sql.includes("INSERT INTO fbr_reporting_intents"),
      );
      expect(call).toBeDefined();
      const [
        intentId,
        storeId,
        saleId,
        terminalId,
        actorId,
        businessOperationId,
        snapshotJson,
        hash,
        postingConfigJson,
        eligibilityProposal,
        eligibilityReason,
        environment,
        taxpayerIdentity,
        createdAt,
        reportingEnabled,
      ] = call![1];
      return {
        sql: call![0] as string,
        intentId,
        storeId,
        saleId,
        terminalId,
        actorId,
        businessOperationId,
        snapshot: JSON.parse(snapshotJson),
        hash,
        postingConfig: JSON.parse(postingConfigJson),
        eligibilityProposal,
        eligibilityReason,
        environment,
        taxpayerIdentity,
        createdAt,
        reportingEnabled,
      };
    }

    function sellTaxedProduct(overrides: Partial<SellProduct> = {}) {
      TestBed.inject(SellCatalogRepository).findProductsByIds = jest
        .fn()
        .mockResolvedValue([{ ...taxedProduct, ...overrides }]);
    }

    it("snapshots reporting ON and the store's environment when registered and not paused", async () => {
      storeReturns(registeredStore);

      await repository.submit(request, context);

      const intent = intentWrite();
      expect(intent.sql).toContain("reporting_enabled");
      expect(intent.storeId).toBe(context.storeId);
      expect(intent.terminalId).toBe("POS-TERMINAL-01");
      expect(intent.actorId).toBe(context.userId);
      expect(intent.hash).toMatch(/^[a-f0-9]{64}$/);
      expect(intent.reportingEnabled).toBe(1);
      expect(intent.eligibilityProposal).toBe("REPORTABLE");
      expect(intent.environment).toBe("PRODUCTION");
      expect(intent.taxpayerIdentity).toBe("1234567-8");
      expect(intent.postingConfig).toMatchObject({
        fbrRegistered: true,
        reportingEnabled: true,
        environment: "PRODUCTION",
        sellerProvince: "SD",
      });
      expect(intent.snapshot).toMatchObject({
        invoiceNumber: "INV-123",
        seller: { name: "Al-Madina Traders", ntn: "1234567-8", province: "SD" },
        totals: { total: "100.00", paid: "100.00" },
      });
    });

    it("holds the receipt for FBR's number only when the sale is reported and the till is online", async () => {
      const holdFlag = () =>
        execute.mock.calls.find(([sql]) =>
          sql.includes("receipt_commits"),
        )![1][1];

      storeReturns(registeredStore);
      const reported = await repository.submit(request, context);
      expect(reported.awaitingFbr).toBe(true);
      expect(holdFlag()).toBe(1);

      execute.mockClear();
      online.set(false);
      const offline = await repository.submit(request, context);
      expect(offline.awaitingFbr).toBe(false);
      expect(holdFlag()).toBe(0);

      execute.mockClear();
      online.set(true);
      storeReturns({ ...registeredStore, fbr_reporting_enabled: 0 });
      const paused = await repository.submit(request, context);
      expect(paused.awaitingFbr).toBe(false);
      expect(holdFlag()).toBe(0);
    });

    it("still writes the record but snapshots reporting OFF while the owner has paused reporting", async () => {
      storeReturns({ ...registeredStore, fbr_reporting_enabled: 0 });

      await repository.submit(request, context);

      const intent = intentWrite();
      expect(intent.reportingEnabled).toBe(0);
      expect(intent.eligibilityProposal).toBe("REPORTING_OFF");
      expect(intent.postingConfig.reportingEnabled).toBe(false);
      // Registration is permanent: pausing does not unregister the store.
      expect(intent.postingConfig.fbrRegistered).toBe(true);
    });

    it("snapshots reporting OFF for a store not registered with FBR, even if sales-tax REGISTERED", async () => {
      storeReturns({
        ...registeredStore,
        fbr_registered: 0,
        fbr_reporting_enabled: 1,
      });

      await repository.submit(request, context);

      const intent = intentWrite();
      expect(intent.reportingEnabled).toBe(0);
      expect(intent.eligibilityProposal).toBe("NOT_REGISTERED");
    });

    it("never invents a taxpayer identity for a store without an NTN", async () => {
      storeReturns({
        id: context.storeId,
        name: "Corner Shop",
        ntn: null,
        seller_province_code: "KP",
        fbr_registered: 0,
      });

      await repository.submit(request, context);

      const intent = intentWrite();
      expect(intent.taxpayerIdentity).toBeNull();
      expect(intent.snapshot.seller.ntn).toBeNull();
      expect(intent.environment).toBe("SANDBOX");
      expect(intent.reportingEnabled).toBe(0);
    });

    it("writes per-line tax-inclusive values, FBR unit, discount share and tax treatment for FBR", async () => {
      storeReturns(registeredStore);
      sellTaxedProduct();

      await repository.submit(taxedRequest, context);

      const { snapshot } = intentWrite();
      expect(snapshot.items).toEqual([
        expect.objectContaining({
          productName: "Cooking Oil 1L",
          pctCode: "1517.10.90",
          quantity: "2.00",
          uoM: "Liter",
          unitPrice: "118.00",
          salesTaxRate: "18.0000",
          rate: "18%",
          saleType: "Goods at standard rate (default)",
          // 2 x 118.00 - 10.00 discount = 226.00 paid; 34.47 of it is sales tax.
          taxableAmount: "191.53",
          salesTaxAmount: "34.47",
          discountAmount: "10.00",
          lineTotal: "226.00",
          furtherTaxAmount: "0.00",
          extraTaxAmount: "0.00",
          taxClassification: "STANDARD_RATED",
          retailPrice: null,
        }),
      ]);
      expect(snapshot.totals).toMatchObject({
        subtotal: "236.00",
        discount: "10.00",
        taxable: "191.53",
        tax: "34.47",
        total: "226.00",
      });
    });

    it("sends the printed retail price only for 3rd Schedule goods", async () => {
      storeReturns(registeredStore);
      sellTaxedProduct({
        taxClassification: "THIRD_SCHEDULE",
        retailPrice: "125.00",
        sroScheduleNo: "THIRD SCHEDULE",
      });

      await repository.submit(taxedRequest, context);

      const [item] = intentWrite().snapshot.items;
      expect(item.retailPrice).toBe("250.00");
      expect(item.sroScheduleNo).toBe("THIRD SCHEDULE");
      expect(item.saleType).toBe("3rd Schedule Goods");
      // Tax comes from the printed price: 250.00 - 250.00 x 100 / 118.
      expect(item.salesTaxAmount).toBe("38.14");
      expect(item.taxableAmount).toBe("187.86");
    });

    it("sends the SRO item and Exempt rate for exempt goods", async () => {
      storeReturns(registeredStore);
      sellTaxedProduct({
        taxClassification: "EXEMPT",
        taxRate: "0.0000",
        sroScheduleNo: "6th Schd Table I",
        sroItemSerialNo: "100",
      });

      await repository.submit(taxedRequest, context);

      const [item] = intentWrite().snapshot.items;
      expect(item).toMatchObject({
        rate: "Exempt",
        saleType: "Exempt goods",
        sroScheduleNo: "6th Schd Table I",
        sroItemSerialNo: "100",
        salesTaxAmount: "0.00",
        taxableAmount: "226.00",
      });
    });

    it("defaults a walk-in buyer to the store's province", async () => {
      storeReturns(registeredStore);

      await repository.submit(request, context);

      expect(intentWrite().snapshot.buyer).toMatchObject({
        name: "Walk-in Customer",
        registrationType: "UNREGISTERED",
        province: "SD",
      });
    });

    it("dates an after-midnight sale by Pakistan time, not UTC", async () => {
      storeReturns(registeredStore);
      // 01:30 on 14 Oct in Karachi is still 13 Oct in UTC.
      jest.useFakeTimers().setSystemTime(new Date("2026-10-14T01:30:00+05:00"));
      try {
        await repository.submit(request, context);
      } finally {
        jest.useRealTimers();
      }

      const intent = intentWrite();
      expect(intent.createdAt).toBe("2026-10-13T20:30:00.000Z");
      expect(intent.snapshot.invoiceDate).toBe("2026-10-14");
    });

    it("does not write a reporting record when saving a draft", async () => {
      storeReturns(registeredStore);
      await repository.submit(
        {
          ...request,
          saleStatus: "IN_PROGRESS",
          payments: [],
          totalPaidPrice: "0.00",
        },
        context,
      );

      const intentCall = execute.mock.calls.find(([sql]) =>
        sql.includes("INSERT INTO fbr_reporting_intents"),
      );
      expect(intentCall).toBeUndefined();
    });
  });
});

describe("FBR reporting helpers", () => {
  it.each([
    [null, "NOT_REGISTERED", false],
    [{ fbr_registered: 0, fbr_reporting_enabled: 1 }, "NOT_REGISTERED", false],
    [{ fbr_registered: 1, fbr_reporting_enabled: 0 }, "REPORTING_OFF", false],
    [{ fbr_registered: 1, fbr_reporting_enabled: 1 }, "REPORTABLE", true],
  ] as const)(
    "fiscalReportingGate(%j) proposes %s",
    (store, proposal, reporting) => {
      const gate = fiscalReportingGate(store);
      expect(gate.eligibilityProposal).toBe(proposal);
      expect(gate.reportingEnabled).toBe(reporting);
    },
  );

  it("only targets PRODUCTION when the store says so", () => {
    expect(
      fiscalReportingGate({ fbr_environment: "PRODUCTION" }).environment,
    ).toBe("PRODUCTION");
    expect(fiscalReportingGate({ fbr_environment: "bogus" }).environment).toBe(
      "SANDBOX",
    );
  });

  it("dates by the store timezone and falls back to Pakistan for an unknown zone", () => {
    expect(localInvoiceDate("2026-10-13T20:30:00.000Z", "Asia/Karachi")).toBe(
      "2026-10-14",
    );
    expect(localInvoiceDate("2026-10-13T20:30:00.000Z", "Not/AZone")).toBe(
      "2026-10-14",
    );
    expect(localInvoiceDate("2026-10-13T20:30:00.000Z", null)).toBe(
      "2026-10-14",
    );
  });
});
