import { TestBed } from "@angular/core/testing";
import { of } from "rxjs";

import { DatabaseService } from "../../../core/database/database.service";
import { TaxLedgerRecord } from "../../../core/powersync/app-schema";
import { TaxReportsRepository } from "./tax-reports.repository";

jest.mock("../../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));
import { taxLedgerRecord } from "../domain/tax-ledger.fixture";

describe("TaxReportsRepository", () => {
  let repository: TaxReportsRepository;
  const mockWatch = jest.fn();

  beforeEach(() => {
    mockWatch.mockReset();
    TestBed.configureTestingModule({
      providers: [
        {
          provide: DatabaseService,
          useValue: { watch: mockWatch },
        },
        TaxReportsRepository,
      ],
    });

    repository = TestBed.inject(TaxReportsRepository);
  });

  it("queries stores and tax_ledgers for Annexure C", (done) => {
    mockWatch.mockImplementation((sql: string) => {
      if (sql.includes("FROM stores")) {
        return of([
          {
            id: "store-1",
            name: "Super Mart",
            ntn: "1234567-8",
            strn: "1234567890123",
            taxpayer_category: "INDIVIDUAL",
          },
        ]);
      }
      return of<TaxLedgerRecord[]>([
        taxLedgerRecord({
          id: "tl-1",
          store_id: "store-1",
          tax_period: "2026-10",
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "sale-1",
          invoice_number: "INV-100",
          party_type: "CUSTOMER",
          party_registration_status: "REGISTERED",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "100.00",
          tax_amount: "18.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-01T10:00:00Z",
          date_created: "2026-10-01T10:00:00Z",
          last_updated: "2026-10-01T10:00:00Z",
        }),
      ]);
    });

    repository.watchAnnexureC("store-1", "2026-10").subscribe((data) => {
      expect(data.storeName).toBe("Super Mart");
      expect(data.rows.length).toBe(1);
      expect(data.rows[0].salesTax).toBe("18.00");
      done();
    });
  });

  it("queries tax summary and applies Section 8B reconciliation", (done) => {
    mockWatch.mockImplementation((sql: string) => {
      if (sql.includes("FROM stores")) {
        return of([
          {
            id: "store-1",
            name: "Super Mart",
            ntn: "1234567-8",
            strn: "1234567890123",
            taxpayer_category: "INDIVIDUAL",
          },
        ]);
      }
      return of<TaxLedgerRecord[]>([
        taxLedgerRecord({
          id: "tl-out",
          store_id: "store-1",
          tax_period: "2026-10",
          transaction_type: "SALE",
          direction: "OUTPUT",
          document_id: "s-1",
          invoice_number: "INV-01",
          party_type: "CUSTOMER",
          party_registration_status: "REGISTERED",
          tax_type: "SALES_TAX",
          tax_rate: "18.00",
          taxable_base: "1000.00",
          tax_amount: "180.00",
          is_recoverable: 1,
          is_inadmissible: 0,
          occurred_at: "2026-10-01T10:00:00Z",
          date_created: "2026-10-01T10:00:00Z",
          last_updated: "2026-10-01T10:00:00Z",
        }),
      ]);
    });

    repository.watchTaxSummary("store-1", "2026-10").subscribe((summary) => {
      expect(summary.totalOutputTax).toBe("180.00");
      expect(summary.section8bCapPercentage).toBe("90.00");
      done();
    });
  });
});

