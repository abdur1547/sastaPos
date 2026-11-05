import { HttpParams } from "@angular/common/http";
import { Injectable } from "@angular/core";
import { Observable } from "rxjs";

import { BaseApiService } from "../../../core/http/base-api.service";
import { SalesReportFilters } from "../models/sales-report.model";

@Injectable({ providedIn: "root" })
export class SalesReportApiService extends BaseApiService {
  downloadSalesReport(
    fromDate: string,
    toDate: string,
    format: "CSV" | "PDF",
    filters?: Partial<SalesReportFilters>,
  ): Observable<Blob> {
    let params = new HttpParams()
      .set("from_date", fromDate)
      .set("to_date", toDate)
      .set("format", format);

    if (filters?.cashierId) {
      params = params.set("userId", filters.cashierId);
    }
    if (filters?.customerId) {
      params = params.set("customerId", filters.customerId);
    }
    if (filters?.saleType && filters.saleType !== "ALL") {
      params = params.set("saleType", filters.saleType);
    }
    if (filters?.paymentMethod && filters.paymentMethod !== "ALL") {
      params = params.set("paymentMethod", filters.paymentMethod);
    }

    return this.http.get(this.url("/api/reports/sales-report"), {
      params,
      responseType: "blob",
    });
  }
}

