import { Injectable, inject } from "@angular/core";
import { Observable, combineLatest, map, of } from "rxjs";

import { DatabaseService } from "../../../core/database/database.service";
import { TaxLedgerRecord } from "../../../core/powersync/app-schema";
import {
  calculateAnnexureAFromLedgers,
  calculateAnnexureCFromLedgers,
  calculateTaxSummaryFromLedgers,
  calculateWithholdingStatementFromLedgers,
} from "../domain/tax-reports-calculator";
import {
  AnnexureAReportData,
  AnnexureCReportData,
  TaxSummaryData,
  WithholdingStatementData,
  WithholdingTypeFilter,
} from "../models/tax-reports.model";

export interface StoreTaxIdentity {
  readonly name?: string | null;
  readonly ntn?: string | null;
  readonly strn?: string | null;
  readonly taxpayerCategory?: string | null;
}

@Injectable({ providedIn: "root" })
export class TaxReportsRepository {
  private readonly database = inject(DatabaseService);

  private watchStoreIdentity(storeId: string): Observable<StoreTaxIdentity> {
    if (!storeId) {
      return of({
        name: "Store",
        ntn: "",
        strn: "",
        taxpayerCategory: "INDIVIDUAL",
      });
    }

    return this.database
      .watch(
        "SELECT id, name, ntn, strn, taxpayer_category FROM stores WHERE id = ?",
        [storeId],
      )
      .pipe(
        map((stores) => {
          const s = stores[0];
          return {
            name: s?.["name"] != null ? String(s["name"]) : "Store",
            ntn: s?.["ntn"] != null ? String(s["ntn"]) : "",
            strn: s?.["strn"] != null ? String(s["strn"]) : "",
            taxpayerCategory:
              s?.["taxpayer_category"] != null
                ? String(s["taxpayer_category"])
                : "INDIVIDUAL",
          };
        }),
      );
  }

  watchAnnexureC(
    storeId: string,
    taxPeriod: string,
  ): Observable<AnnexureCReportData> {
    const store$ = this.watchStoreIdentity(storeId);
    const ledgers$ = this.database
      .watch(
        `SELECT * FROM tax_ledgers
         WHERE store_id = ? AND tax_period = ? AND direction = 'OUTPUT'
         ORDER BY datetime(occurred_at) ASC, id ASC`,
        [storeId, taxPeriod],
      )
      .pipe(
        map((rows) => rows as unknown as readonly TaxLedgerRecord[]),
      );

    return combineLatest([store$, ledgers$]).pipe(
      map(([store, ledgers]) =>
        calculateAnnexureCFromLedgers(store, taxPeriod, ledgers),
      ),
    );
  }

  watchTaxSummary(
    storeId: string,
    taxPeriod: string,
  ): Observable<TaxSummaryData> {
    const store$ = this.watchStoreIdentity(storeId);
    const ledgers$ = this.database
      .watch(
        `SELECT * FROM tax_ledgers
         WHERE store_id = ? AND tax_period = ?
         ORDER BY datetime(occurred_at) ASC, id ASC`,
        [storeId, taxPeriod],
      )
      .pipe(
        map((rows) => rows as unknown as readonly TaxLedgerRecord[]),
      );

    return combineLatest([store$, ledgers$]).pipe(
      map(([store, ledgers]) =>
        calculateTaxSummaryFromLedgers(store, taxPeriod, ledgers),
      ),
    );
  }

  watchWithholdingStatement(
    storeId: string,
    taxPeriod: string,
    type: WithholdingTypeFilter = "ALL",
  ): Observable<WithholdingStatementData> {
    const store$ = this.watchStoreIdentity(storeId);
    const ledgers$ = this.database
      .watch(
        `SELECT * FROM tax_ledgers
         WHERE store_id = ? AND tax_period = ?
         ORDER BY datetime(occurred_at) ASC, id ASC`,
        [storeId, taxPeriod],
      )
      .pipe(
        map((rows) => rows as unknown as readonly TaxLedgerRecord[]),
      );

    return combineLatest([store$, ledgers$]).pipe(
      map(([store, ledgers]) =>
        calculateWithholdingStatementFromLedgers(store, taxPeriod, type, ledgers),
      ),
    );
  }

  watchAnnexureA(
    storeId: string,
    taxPeriod: string,
  ): Observable<AnnexureAReportData> {
    const store$ = this.watchStoreIdentity(storeId);
    const ledgers$ = this.database
      .watch(
        `SELECT * FROM tax_ledgers
         WHERE store_id = ? AND tax_period = ? AND direction = 'INPUT'
         ORDER BY datetime(occurred_at) ASC, id ASC`,
        [storeId, taxPeriod],
      )
      .pipe(
        map((rows) => rows as unknown as readonly TaxLedgerRecord[]),
      );

    return combineLatest([store$, ledgers$]).pipe(
      map(([store, ledgers]) =>
        calculateAnnexureAFromLedgers(store, taxPeriod, ledgers),
      ),
    );
  }
}
