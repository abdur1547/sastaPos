import { provideHttpClient } from "@angular/common/http";
import {
  HttpTestingController,
  provideHttpClientTesting,
} from "@angular/common/http/testing";
import { TestBed } from "@angular/core/testing";

import { InventoryApiService } from "./inventory-api.service";

describe("InventoryApiService", () => {
  let service: InventoryApiService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        InventoryApiService,
      ],
    });

    service = TestBed.inject(InventoryApiService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it("requests inventory-report CSV download with correct query params", () => {
    service
      .downloadInventoryReport("2026-01-01", "2026-12-31", "CSV", {
        productId: "p-1",
        unitOfMeasureId: "u-1",
        direction: "IN",
        type: "ADJUSTMENT_IN",
        reason: "OPENING_STOCK",
        costStatus: "KNOWN",
        search: "Flour",
        reversalOnly: true,
      })
      .subscribe((blob) => {
        expect(blob).toBeTruthy();
      });

    const req = httpMock.expectOne(
      (r) =>
        r.url.endsWith("/api/reports/inventory-report") &&
        r.params.get("from_date") === "2026-01-01" &&
        r.params.get("to_date") === "2026-12-31" &&
        r.params.get("format") === "CSV" &&
        r.params.get("productId") === "p-1" &&
        r.params.get("unitOfMeasureId") === "u-1" &&
        r.params.get("direction") === "IN" &&
        r.params.get("type") === "ADJUSTMENT_IN" &&
        r.params.get("reason") === "OPENING_STOCK" &&
        r.params.get("costStatus") === "KNOWN" &&
        r.params.get("search") === "Flour" &&
        r.params.get("isReversal") === "true",
    );
    expect(req.request.method).toBe("GET");
    expect(req.request.responseType).toBe("blob");
    req.flush(new Blob(["test-csv"]));
  });

  it("requests inventory-report PDF download without optional params", () => {
    service
      .downloadInventoryReport("2026-11-01", "2026-11-30", "PDF")
      .subscribe((blob) => {
        expect(blob).toBeTruthy();
      });

    const req = httpMock.expectOne(
      (r) =>
        r.url.endsWith("/api/reports/inventory-report") &&
        r.params.get("from_date") === "2026-11-01" &&
        r.params.get("to_date") === "2026-11-30" &&
        r.params.get("format") === "PDF" &&
        !r.params.has("productId"),
    );
    expect(req.request.method).toBe("GET");
    expect(req.request.responseType).toBe("blob");
    req.flush(new Blob(["test-pdf"]));
  });
});

