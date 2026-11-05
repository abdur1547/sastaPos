import { HttpParams } from "@angular/common/http";
import { Injectable } from "@angular/core";
import { Observable } from "rxjs";

import { BaseApiService } from "../../core/http/base-api.service";

@Injectable({ providedIn: "root" })
export class CustomerStatementApiService extends BaseApiService {
  downloadStatement(
    customerId: string,
    format: "CSV" | "PDF",
    from?: string | null,
    to?: string | null,
  ): Observable<Blob> {
    let params = new HttpParams().set("format", format);
    if (from) {
      params = params.set("from", from);
    }
    if (to) {
      params = params.set("to", to);
    }

    return this.http.get(
      this.url(`/api/customers/${customerId}/ledger/export`),
      {
        params,
        responseType: "blob",
      },
    );
  }
}

