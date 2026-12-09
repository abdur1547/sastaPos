import { TaxLedgerRecord } from "../../../core/powersync/app-schema";
import {
  buildAnnexureACsv,
  buildAnnexureCCsv,
  buildWithholdingStatementCsv,
  calculateAnnexureAFromLedgers,
  calculateAnnexureCFromLedgers,
  calculateTaxSummaryFromLedgers,
  calculateWithholdingStatementFromLedgers,
} from "./tax-reports-calculator";
import { taxLedgerRecord } from "./tax-ledger.fixture";

describe("tax-reports-calculator", () => {
  const mockStore = {
    name: "Al-Rehman Superstore",
    ntn: "1234567-8",
    strn: "1234567890123",
    taxpayerCategory: "INDIVIDUAL",
  };

  const period = "2026-10";

  describe("calculateAnnexureCFromLedgers & buildAnnexureCCsv", () => {
    it("correctly groups entries, calculates 17 statutory columns and summary cards", () => {
      const ledgers: TaxLedgerRecord[] = [
        // Registered customer sale item: Sales tax 18% on 200.00
        taxLedgerRecord({
          id: "tl-1",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "sale-1",
          document_item_id: "item-1",
          invoice_number: "INV-001",
          party_type: "CUSTOMER",
          party_id: "cust-1",
          party_name: "Alpha Corp",
          party_ntn: "2345678-9",
          party_strn: "3277876111111",
          party_cnic: null,
          party_registration_status: "REGISTERED",
          party_province: "PB",
          buyer_type: "BUSINESS",
          pct_code: "1006.3010",
          sale_type: "Standard",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "200.00",
          tax_amount: "36.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          inadmissible_reason: null,
          reversal_of_tax_entry_id: null,
          occurred_at: "2026-10-15T10:00:00Z",
          date_created: "2026-10-15T10:00:00Z",
          last_updated: "2026-10-15T10:00:00Z",
        }),
        // Unregistered customer sale item: Sales tax 18% on 100.00 + Further Tax 4% on 100.00
        taxLedgerRecord({
          id: "tl-2",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "sale-2",
          document_item_id: "item-2",
          invoice_number: "INV-002",
          party_type: "CUSTOMER",
          party_id: "cust-2",
          party_name: "Walk-in Buyer",
          party_ntn: null,
          party_strn: null,
          party_cnic: "3520112345671",
          party_registration_status: "UNREGISTERED",
          party_province: "PB",
          buyer_type: "END_CONSUMER",
          pct_code: "1006.3010",
          sale_type: "Standard",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "100.00",
          tax_amount: "18.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          inadmissible_reason: null,
          reversal_of_tax_entry_id: null,
          occurred_at: "2026-10-16T11:00:00Z",
          date_created: "2026-10-16T11:00:00Z",
          last_updated: "2026-10-16T11:00:00Z",
        }),
        taxLedgerRecord({
          id: "tl-3",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "sale-2",
          document_item_id: "item-2",
          invoice_number: "INV-002",
          party_type: "CUSTOMER",
          party_id: "cust-2",
          party_name: "Walk-in Buyer",
          party_ntn: null,
          party_strn: null,
          party_cnic: "3520112345671",
          party_registration_status: "UNREGISTERED",
          party_province: "PB",
          buyer_type: "END_CONSUMER",
          pct_code: "1006.3010",
          sale_type: "Standard",
          tax_type: "FURTHER_TAX",
          tax_rate: "4.00",
          taxable_base: "100.00",
          tax_amount: "4.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          inadmissible_reason: null,
          reversal_of_tax_entry_id: null,
          occurred_at: "2026-10-16T11:00:00Z",
          date_created: "2026-10-16T11:00:00Z",
          last_updated: "2026-10-16T11:00:00Z",
        }),
      ];

      const report = calculateAnnexureCFromLedgers(mockStore, period, ledgers);

      expect(report.rows.length).toBe(2);
      expect(report.rows[0].buyerName).toBe("Alpha Corp");
      expect(report.rows[0].buyerRegistrationStatus).toBe("REGISTERED");
      expect(report.rows[0].taxableValue).toBe("200.00");
      expect(report.rows[0].salesTax).toBe("36.00");
      expect(report.rows[0].furtherTax).toBe("0.00");
      expect(report.rows[0].totalInvoiceValue).toBe("236.00");

      expect(report.rows[1].buyerName).toBe("Walk-in Buyer");
      expect(report.rows[1].buyerRegistrationStatus).toBe("UNREGISTERED");
      expect(report.rows[1].buyerIdentifier).toBe("3520112345671");
      expect(report.rows[1].taxableValue).toBe("100.00");
      expect(report.rows[1].salesTax).toBe("18.00");
      expect(report.rows[1].furtherTax).toBe("4.00");
      expect(report.rows[1].totalInvoiceValue).toBe("122.00");

      // Summary Cards Verification
      expect(report.summary.totalRegisteredTaxableValue).toBe("200.00");
      expect(report.summary.totalRegisteredSalesTax).toBe("36.00");
      expect(report.summary.totalUnregisteredTaxableValue).toBe("100.00");
      expect(report.summary.totalUnregisteredSalesTax).toBe("18.00");
      expect(report.summary.totalUnregisteredFurtherTax).toBe("4.00");
      expect(report.summary.totalOutputSalesTaxPayable).toBe("54.00");
      expect(report.summary.totalFurtherTaxPayable).toBe("4.00");

      const csv = buildAnnexureCCsv(report);
      expect(csv).toContain("Annexure C - Sales Tax Register");
      expect(csv).toContain("Alpha Corp");
      expect(csv).toContain("Walk-in Buyer");
      expect(csv).toContain("Total Output Sales Tax Payable,54.00");
    });
  });

  describe("calculateTaxSummaryFromLedgers (UC 7c & Section 8B Reconciliation)", () => {
    it("enforces Section 8B 90% cap and carried-forward input tax for INDIVIDUAL store", () => {
      const ledgers: TaxLedgerRecord[] = [
        // Output sales tax: 180,000.00
        taxLedgerRecord({
          id: "tl-out-1",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "sale-1",
          invoice_number: "INV-100",
          party_type: "CUSTOMER",
          party_registration_status: "REGISTERED",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "1000000.00",
          tax_amount: "180000.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-10T10:00:00Z",
          date_created: "2026-10-10T10:00:00Z",
          last_updated: "2026-10-10T10:00:00Z",
        }),
        // Output Further tax: 15,200.00
        taxLedgerRecord({
          id: "tl-out-2",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "sale-2",
          invoice_number: "INV-101",
          party_type: "CUSTOMER",
          party_registration_status: "UNREGISTERED",
          tax_type: "FURTHER_TAX",
          tax_rate: "4.00",
          taxable_base: "380000.00",
          tax_amount: "15200.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-12T10:00:00Z",
          date_created: "2026-10-12T10:00:00Z",
          last_updated: "2026-10-12T10:00:00Z",
        }),
        // Output WHT by buyers: 3,600.00
        taxLedgerRecord({
          id: "tl-out-3",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "sale-3",
          invoice_number: "INV-102",
          party_type: "CUSTOMER",
          party_registration_status: "REGISTERED",
          tax_type: "SALES_TAX_WITHHELD",
          tax_rate: "2.00",
          taxable_base: "180000.00",
          tax_amount: "3600.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-14T10:00:00Z",
          date_created: "2026-10-14T10:00:00Z",
          last_updated: "2026-10-14T10:00:00Z",
        }),
        // Input eligible tax: 170,000.00
        taxLedgerRecord({
          id: "tl-in-1",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "PURCHASE",
          direction: "INPUT",
          document_id: "pur-1",
          invoice_number: "PUR-01",
          party_type: "VENDOR",
          party_registration_status: "REGISTERED",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "944444.44",
          tax_amount: "170000.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-05T10:00:00Z",
          date_created: "2026-10-05T10:00:00Z",
          last_updated: "2026-10-05T10:00:00Z",
        }),
      ];

      const summary = calculateTaxSummaryFromLedgers(
        { strn: "1234567890123", taxpayerCategory: "INDIVIDUAL" },
        period,
        ledgers,
      );

      // Section 8B 90% cap:
      // A = 180,000.00
      // B = 170,000.00
      // Cap = 0.90 * 180,000 = 162,000.00
      // C (max allowable) = 162,000.00
      // Carried forward = 170,000 - 162,000 = 8,000.00
      // D (net sales tax payable) = 180,000 - 162,000 = 18,000.00
      // E (further tax payable, 100% cash) = 15,200.00
      // F (withheld by buyers) = 3,600.00
      // Final challan payable = 18,000 + 15,200 - 3,600 = 29,600.00
      expect(summary.totalOutputTax).toBe("180000.00");
      expect(summary.totalEligibleInputTax).toBe("170000.00");
      expect(summary.section8bCapPercentage).toBe("90.00");
      expect(summary.maxAllowableInputTax).toBe("162000.00");
      expect(summary.inputTaxCarriedForward).toBe("8000.00");
      expect(summary.netSalesTaxPayable).toBe("18000.00");
      expect(summary.furtherTaxPayable).toBe("15200.00");
      expect(summary.salesTaxWithheldByBuyers).toBe("3600.00");
      expect(summary.netPayableToFBR).toBe("29600.00");
    });

    it("allows 100% input tax for COMPANY store category", () => {
      const ledgers: TaxLedgerRecord[] = [
        taxLedgerRecord({
          id: "tl-out-1",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "sale-1",
          invoice_number: "INV-100",
          party_type: "CUSTOMER",
          party_registration_status: "REGISTERED",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "100000.00",
          tax_amount: "18000.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-10T10:00:00Z",
          date_created: "2026-10-10T10:00:00Z",
          last_updated: "2026-10-10T10:00:00Z",
        }),
        taxLedgerRecord({
          id: "tl-in-1",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "PURCHASE",
          direction: "INPUT",
          document_id: "pur-1",
          invoice_number: "PUR-01",
          party_type: "VENDOR",
          party_registration_status: "REGISTERED",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "90000.00",
          tax_amount: "16200.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-05T10:00:00Z",
          date_created: "2026-10-05T10:00:00Z",
          last_updated: "2026-10-05T10:00:00Z",
        }),
      ];

      const summary = calculateTaxSummaryFromLedgers(
        { strn: "1234567890123", taxpayerCategory: "COMPANY" },
        period,
        ledgers,
      );

      expect(summary.section8bCapPercentage).toBe("100.00");
      expect(summary.maxAllowableInputTax).toBe("16200.00");
      expect(summary.inputTaxCarriedForward).toBe("0.00");
      expect(summary.netSalesTaxPayable).toBe("1800.00");
      expect(summary.netPayableToFBR).toBe("1800.00");
    });
  });

  describe("calculateWithholdingStatementFromLedgers & buildWithholdingStatementCsv", () => {
    it("filters and computes withholding statement totals accurately", () => {
      const ledgers: TaxLedgerRecord[] = [
        taxLedgerRecord({
          id: "tl-w1",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "sale-1",
          invoice_number: "INV-001",
          party_type: "CUSTOMER",
          party_name: "Apex Trading",
          party_ntn: "1122334-5",
          party_strn: "17001122334",
          party_registration_status: "REGISTERED",
          tax_type: "SALES_TAX_WITHHELD",
          tax_rate: "2.00",
          taxable_base: "50000.00",
          tax_amount: "1000.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-05T10:00:00Z",
          date_created: "2026-10-05T10:00:00Z",
          last_updated: "2026-10-05T10:00:00Z",
        }),
        taxLedgerRecord({
          id: "tl-w2",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "PURCHASE",
          direction: "INPUT",
          document_id: "pur-1",
          invoice_number: "PUR-100",
          party_type: "VENDOR",
          party_name: "Service Provider Ltd",
          party_ntn: "9988776-5",
          party_strn: null,
          party_registration_status: "REGISTERED",
          tax_type: "INCOME_TAX_WITHHELD",
          tax_rate: "5.50",
          taxable_base: "20000.00",
          tax_amount: "1100.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-08T10:00:00Z",
          date_created: "2026-10-08T10:00:00Z",
          last_updated: "2026-10-08T10:00:00Z",
        }),
      ];

      const allReport = calculateWithholdingStatementFromLedgers(
        mockStore,
        period,
        "ALL",
        ledgers,
      );
      expect(allReport.rows.length).toBe(2);
      expect(allReport.summary.totalEntries).toBe(2);
      expect(allReport.summary.totalTaxableBase).toBe("70000.00");
      expect(allReport.summary.totalSalesTaxWithheld).toBe("1000.00");
      expect(allReport.summary.totalIncomeTaxWithheld).toBe("1100.00");
      expect(allReport.summary.grandTotalWithheld).toBe("2100.00");

      const salesTaxOnly = calculateWithholdingStatementFromLedgers(
        mockStore,
        period,
        "SALES_TAX",
        ledgers,
      );
      expect(salesTaxOnly.rows.length).toBe(1);
      expect(salesTaxOnly.rows[0].documentNumber).toBe("INV-001");
      expect(salesTaxOnly.summary.grandTotalWithheld).toBe("1000.00");

      const csv = buildWithholdingStatementCsv(allReport);
      expect(csv).toContain("Withholding Tax Statement (Scope: ALL)");
      expect(csv).toContain("Apex Trading");
      expect(csv).toContain("Service Provider Ltd");
      expect(csv).toContain("Grand Total Withholding Tax,2100.00");
    });
  });

  describe("calculateAnnexureAFromLedgers & buildAnnexureACsv", () => {
    it("distinguishes admissible vs inadmissible input tax with statutory reason breakdown", () => {
      const ledgers: TaxLedgerRecord[] = [
        // Admissible input tax
        taxLedgerRecord({
          id: "tl-a1",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "PURCHASE",
          direction: "INPUT",
          document_id: "pur-1",
          invoice_number: "SUP-001",
          party_type: "VENDOR",
          party_name: "Premier Mills",
          party_ntn: "1234567-8",
          party_strn: "1234567890123",
          party_registration_status: "REGISTERED",
          pct_code: "5201.0010",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "100000.00",
          tax_amount: "18000.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          inadmissible_reason: null,
          occurred_at: "2026-10-04T10:00:00Z",
          date_created: "2026-10-04T10:00:00Z",
          last_updated: "2026-10-04T10:00:00Z",
        }),
        // Inadmissible input tax: Section 73 banking channel violation (cash > 50,000)
        taxLedgerRecord({
          id: "tl-a2",
          store_id: "store-1",
          tax_period: period,
          transaction_type: "PURCHASE",
          direction: "INPUT",
          document_id: "pur-2",
          invoice_number: "SUP-002",
          party_type: "VENDOR",
          party_name: "Local Cash Vendor",
          party_ntn: "9876543-2",
          party_strn: "9876543210123",
          party_registration_status: "REGISTERED",
          pct_code: "5201.0010",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "60000.00",
          tax_amount: "10800.00",
          is_recoverable: 0,
          is_inadmissible: 1,
          inadmissible_reason:
            "Cash payment exceeding PKR 50,000 violating Section 73",
          occurred_at: "2026-10-06T10:00:00Z",
          date_created: "2026-10-06T10:00:00Z",
          last_updated: "2026-10-06T10:00:00Z",
        }),
      ];

      const report = calculateAnnexureAFromLedgers(mockStore, period, ledgers);

      expect(report.rows.length).toBe(2);
      expect(report.rows[0].admissibilityStatus).toBe("Admissible");
      expect(report.rows[0].recoverableInputTax).toBe("18000.00");

      expect(report.rows[1].admissibilityStatus).toBe("Inadmissible");
      expect(report.rows[1].inadmissibleReason).toContain("Section 73");
      expect(report.rows[1].recoverableInputTax).toBe("0.00");

      expect(report.summary.totalPurchaseValue).toBe("160000.00");
      expect(report.summary.totalInputTaxPaid).toBe("28800.00");
      expect(report.summary.totalAdmissibleInputTax).toBe("18000.00");
      expect(report.summary.totalInadmissibleInputTax).toBe("10800.00");
      expect(
        report.summary.inadmissibleByReason[
          "Cash payment exceeding PKR 50,000 violating Section 73"
        ],
      ).toBe("10800.00");

      const csv = buildAnnexureACsv(report);
      expect(csv).toContain("Annexure A - Purchase Tax Register");
      expect(csv).toContain("Premier Mills");
      expect(csv).toContain("Local Cash Vendor");
      expect(csv).toContain("Total Admissible Input Tax,18000.00");
    });
  });
});

