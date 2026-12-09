import {
  buildClientSalesReportCsv,
  parseLocalDate,
  resolveReportDateRange,
  toIsoDateOnly,
  toSqliteUtc,
} from "./sales-report-utils";
import {
  SalesReportData,
  SalesReportFilters,
} from "../models/sales-report.model";

describe("sales-report-utils", () => {
  describe("toSqliteUtc", () => {
    it("formats dates as YYYY-MM-DD HH:MM:SS", () => {
      const d = new Date("2026-11-05T10:30:00.000Z");
      expect(toSqliteUtc(d)).toBe("2026-11-05 10:30:00");
    });
  });

  describe("toIsoDateOnly", () => {
    it("formats local date as YYYY-MM-DD", () => {
      const d = new Date(2026, 10, 5); // Month is 0-based
      expect(toIsoDateOnly(d)).toBe("2026-11-05");
    });
  });

  describe("parseLocalDate", () => {
    it("parses valid YYYY-MM-DD", () => {
      const d = parseLocalDate("2026-11-05");
      expect(d).not.toBeNull();
      expect(d?.getFullYear()).toBe(2026);
      expect(d?.getMonth()).toBe(10);
      expect(d?.getDate()).toBe(5);
    });

    it("returns null for invalid strings", () => {
      expect(parseLocalDate("invalid")).toBeNull();
      expect(parseLocalDate("")).toBeNull();
    });
  });

  describe("resolveReportDateRange", () => {
    it("resolves 'today' preset correctly", () => {
      const fixedNow = new Date(2026, 10, 5, 12, 0, 0);
      const range = resolveReportDateRange("today", "", "", fixedNow);
      expect(range.fromDateStr).toBe("2026-11-05");
      expect(range.toDateStr).toBe("2026-11-05");
      expect(range.fromSql).toBeDefined();
      expect(range.toSql).toBeDefined();
    });

    it("resolves 'yesterday' preset correctly", () => {
      const fixedNow = new Date(2026, 10, 5, 12, 0, 0);
      const range = resolveReportDateRange("yesterday", "", "", fixedNow);
      expect(range.fromDateStr).toBe("2026-11-04");
      expect(range.toDateStr).toBe("2026-11-04");
    });

    it("resolves 'thisWeek' preset correctly", () => {
      const fixedNow = new Date(2026, 10, 5, 12, 0, 0); // Thursday Nov 5 2026
      const range = resolveReportDateRange("thisWeek", "", "", fixedNow);
      expect(range.fromDateStr).toBe("2026-11-02"); // Monday Nov 2 2026
      expect(range.toDateStr).toBe("2026-11-08"); // Sunday Nov 8 2026
    });

    it("resolves 'thisMonth' preset correctly", () => {
      const fixedNow = new Date(2026, 10, 5, 12, 0, 0);
      const range = resolveReportDateRange("thisMonth", "", "", fixedNow);
      expect(range.fromDateStr).toBe("2026-11-01");
      expect(range.toDateStr).toBe("2026-11-30");
    });

    it("resolves 'custom' preset correctly", () => {
      const range = resolveReportDateRange("custom", "2026-11-01", "2026-11-10");
      expect(range.fromDateStr).toBe("2026-11-01");
      expect(range.toDateStr).toBe("2026-11-10");
    });
  });

  describe("buildClientSalesReportCsv", () => {
    it("generates CSV string with header and totals", () => {
      const filters: SalesReportFilters = {
        datePreset: "today",
        customFrom: "",
        customTo: "",
        cashierId: "",
        customerId: "",
        saleType: "ALL",
        paymentMethod: "ALL",
        status: "ALL",
        search: "",
      };

      const data: SalesReportData = {
        summary: {
          totalSales: "1500.00",
          cashCollected: "1000.00",
          creditAdded: "500.00",
          discountsGiven: "50.00",
          taxCollected: "270.00",
          salesCount: 1,
        },
        sales: [
          {
            index: 1,
            id: "sale-1",
            invoiceNumber: "INV-001",
            soldAt: new Date(2026, 10, 5, 10, 0, 0),
            status: "COMPLETED",
            customerName: "Walk-in",
            cashierName: "Cashier",
            amount: "1500.00",
            paid: "1000.00",
            remaining: "500.00",
            saleType: "DEBIT",
            items: [
              {
                id: "item-1",
                pctCode: "0902.4010",
                productName: "Tea",
                quantity: "1",
                unitPrice: "1500.00",
                discountAmount: "50.00",
                taxRate: "18",
                lineTotal: "1500.00",
              },
            ],
          },
        ],
        refunds: [],
      };

      const csv = buildClientSalesReportCsv(data, filters, "Test Store");
      expect(csv).toContain("Test Store");
      expect(csv).toContain("INV-001");
      expect(csv).toContain("0902.4010");
      expect(csv).toContain("1500.00");
      expect(csv).toContain("Cash Collected");
    });
  });
});
