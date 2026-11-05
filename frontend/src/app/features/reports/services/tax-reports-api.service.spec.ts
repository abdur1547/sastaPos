import { provideHttpClient } from "@angular/common/http";
import {
  HttpTestingController,
  provideHttpClientTesting,
} from "@angular/common/http/testing";
import { TestBed } from "@angular/core/testing";

import { TaxReportsApiService } from "./tax-reports-api.service";

describe("TaxReportsApiService", () => {
  let service: TaxReportsApiService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        TaxReportsApiService,
      ],
    });

    service = TestBed.inject(TaxReportsApiService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it("requests annexure-c CSV download with correct query params", () => {
    service.downloadAnnexureC("2026-10", "CSV").subscribe((blob) => {
      expect(blob).toBeTruthy();
    });

    const req = httpMock.expectOne(
      (r) =>
        r.url.endsWith("/api/reports/annexure-c") &&
        r.params.get("tax_period") === "2026-10" &&
        r.params.get("format") === "CSV",
    );
    expect(req.request.method).toBe("GET");
    expect(req.request.responseType).toBe("blob");
    req.flush(new Blob(["test-csv"]));
  });

  it("requests annexure-a PDF download with correct query params", () => {
    service.downloadAnnexureA("2026-10", "PDF").subscribe((blob) => {
      expect(blob).toBeTruthy();
    });

    const req = httpMock.expectOne(
      (r) =>
        r.url.endsWith("/api/reports/annexure-a") &&
        r.params.get("tax_period") === "2026-10" &&
        r.params.get("format") === "PDF",
    );
    expect(req.request.method).toBe("GET");
    expect(req.request.responseType).toBe("blob");
    req.flush(new Blob(["test-pdf"]));
  });

  it("requests tax-summary JSON with tax_period query param", () => {
    service.getTaxSummary("2026-10").subscribe((summary) => {
      expect(summary.totalOutputTax).toBe("180000.00");
    });

    const req = httpMock.expectOne(
      (r) =>
        r.url.endsWith("/api/reports/tax-summary") &&
        r.params.get("tax_period") === "2026-10",
    );
    expect(req.request.method).toBe("GET");
    req.flush({
      taxPeriod: "2026-10",
      totalOutputTax: "180000.00",
    });
  });

  it("requests withholding statement with tax_period, type, and format", () => {
    service
      .downloadWithholdingStatement("2026-10", "SALES_TAX", "CSV")
      .subscribe((blob) => {
        expect(blob).toBeTruthy();
      });

    const req = httpMock.expectOne(
      (r) =>
        r.url.endsWith("/api/reports/withholding-statement") &&
        r.params.get("tax_period") === "2026-10" &&
        r.params.get("type") === "SALES_TAX" &&
        r.params.get("format") === "CSV",
    );
    expect(req.request.method).toBe("GET");
    req.flush(new Blob(["test-wht-csv"]));
  });
});

