import {
  buildClientCustomerStatementCsv,
  computeBalanceCallout,
  CustomerStatementData,
} from "./customer-statement.model";

describe("customer-statement.model", () => {
  describe("computeBalanceCallout", () => {
    it("returns 'Settled' when balance is 0.00", () => {
      expect(computeBalanceCallout("0.00")).toBe("Settled");
      expect(computeBalanceCallout("0")).toBe("Settled");
    });

    it("returns 'Customer owes you Rs X' when positive", () => {
      expect(computeBalanceCallout("5000.00")).toBe(
        "Customer owes you Rs 5000.00",
      );
      expect(computeBalanceCallout("12.50")).toBe("Customer owes you Rs 12.50");
    });

    it("returns 'You owe customer Rs X' when negative", () => {
      expect(computeBalanceCallout("-300.00")).toBe(
        "You owe customer Rs 300.00",
      );
      expect(computeBalanceCallout("-0.50")).toBe("You owe customer Rs 0.50");
    });
  });

  describe("buildClientCustomerStatementCsv", () => {
    it("generates structured statement CSV with plain-language status", () => {
      const data: CustomerStatementData = {
        summary: {
          openingBalance: "1000.00",
          closingBalance: "2500.00",
          totalDebits: "2000.00",
          totalCredits: "500.00",
          netChange: "1500.00",
          balanceCallout: "Customer owes you Rs 2500.00",
        },
        entries: [
          {
            id: "e-1",
            occurredAt: new Date(2026, 10, 5, 11, 0, 0),
            type: "SALE",
            referenceNumber: "INV-101",
            description: "Sale INV-101",
            debit: "2000.00",
            credit: null,
            runningBalance: "3000.00",
            voided: false,
          },
          {
            id: "e-2",
            occurredAt: new Date(2026, 10, 5, 12, 0, 0),
            type: "PAYMENT",
            referenceNumber: "REC-202",
            description: "Cash Payment",
            debit: null,
            credit: "500.00",
            runningBalance: "2500.00",
            voided: false,
          },
        ],
      };

      const csv = buildClientCustomerStatementCsv(
        data,
        "Ahmed Khan",
        "03001234567",
        "1234567",
        "This Month",
      );

      expect(csv).toContain("CUSTOMER ACCOUNT STATEMENT");
      expect(csv).toContain("Ahmed Khan");
      expect(csv).toContain("03001234567");
      expect(csv).toContain("Customer owes you Rs 2500.00");
      expect(csv).toContain("INV-101");
      expect(csv).toContain("REC-202");
      expect(csv).toContain("2500.00");
    });
  });
});

