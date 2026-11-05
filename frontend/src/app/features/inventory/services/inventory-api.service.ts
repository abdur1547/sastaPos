import { HttpParams } from "@angular/common/http";
import { Injectable } from "@angular/core";
import { Observable } from "rxjs";

import { BaseApiService } from "../../../core/http/base-api.service";
import { InventoryFilters } from "../models/inventory.model";

@Injectable({ providedIn: "root" })
export class InventoryApiService extends BaseApiService {
  downloadInventoryReport(
    fromDate: string,
    toDate: string,
    format: "CSV" | "PDF",
    filters?: Partial<InventoryFilters>,
  ): Observable<Blob> {
    let params = new HttpParams()
      .set("from_date", fromDate)
      .set("to_date", toDate)
      .set("format", format);

    if (filters?.productId) {
      params = params.set("productId", filters.productId);
    }
    if (filters?.unitOfMeasureId) {
      params = params.set("unitOfMeasureId", filters.unitOfMeasureId);
    }
    if (filters?.type && filters.type !== "ALL") {
      params = params.set("type", filters.type);
    }
    if (filters?.direction && filters.direction !== "ALL") {
      params = params.set("direction", filters.direction);
    }
    if (filters?.reason && filters.reason !== "ALL") {
      params = params.set("reason", filters.reason);
    }
    if (filters?.costStatus && filters.costStatus !== "ALL") {
      params = params.set("costStatus", filters.costStatus);
    }
    if (filters?.reversalOnly) {
      params = params.set("isReversal", "true");
    }
    if (filters?.search && filters.search.trim()) {
      params = params.set("search", filters.search.trim());
    }

    return this.http.get(this.url("/api/reports/inventory-report"), {
      params,
      responseType: "blob",
    });
  }
}

