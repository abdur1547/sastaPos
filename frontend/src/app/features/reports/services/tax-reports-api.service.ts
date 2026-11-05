import { HttpParams } from "@angular/common/http";
import { Injectable } from "@angular/core";
import { Observable } from "rxjs";

import { BaseApiService } from "../../../core/http/base-api.service";
import {
  TaxSummaryData,
  WithholdingTypeFilter,
} from "../models/tax-reports.model";

@Injectable({ providedIn: "root" })
export class TaxReportsApiService extends BaseApiService {
  downloadAnnexureC(
    taxPeriod: string,
    format: "CSV" | "PDF",
  ): Observable<Blob> {
    const params = new HttpParams()
      .set("tax_period", taxPeriod)
      .set("format", format);

    return this.http.get(this.url("/api/reports/annexure-c"), {
      params,
      responseType: "blob",
    });
  }

  downloadAnnexureA(
    taxPeriod: string,
    format: "CSV" | "PDF",
  ): Observable<Blob> {
    const params = new HttpParams()
      .set("tax_period", taxPeriod)
      .set("format", format);

    return this.http.get(this.url("/api/reports/annexure-a"), {
      params,
      responseType: "blob",
    });
  }

  getTaxSummary(taxPeriod: string): Observable<TaxSummaryData> {
    const params = new HttpParams().set("tax_period", taxPeriod);

    return this.http.get<TaxSummaryData>(this.url("/api/reports/tax-summary"), {
      params,
    });
  }

  downloadWithholdingStatement(
    taxPeriod: string,
    type: WithholdingTypeFilter = "ALL",
    format: "CSV" | "PDF" = "CSV",
  ): Observable<Blob> {
    const params = new HttpParams()
      .set("tax_period", taxPeriod)
      .set("type", type)
      .set("format", format);

    return this.http.get(this.url("/api/reports/withholding-statement"), {
      params,
      responseType: "blob",
    });
  }
}

