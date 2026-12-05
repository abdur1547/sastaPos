import { provideHttpClient } from "@angular/common/http";
import {
  HttpTestingController,
  provideHttpClientTesting,
} from "@angular/common/http/testing";
import { signal } from "@angular/core";
import { TestBed } from "@angular/core/testing";

import { environment } from "../../../environments/environment";
import { OnlineService } from "../../core/network/online.service";
import { ProductFormValue } from "../products/components/product-form/product-form.model";
import { OnboardingApiService } from "./onboarding-api.service";

describe("online onboarding API", () => {
  const online = signal(true);
  const network = {
    online,
    requireOnline: () => {
      if (!online()) throw new Error("offline");
    },
  };
  let api: OnboardingApiService;
  let http: HttpTestingController;
  let consoleSpy: jest.SpyInstance;
  const base = environment.apiBaseUrl;

  beforeEach(() => {
    consoleSpy = jest.spyOn(console, "error").mockImplementation();
    online.set(true);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: OnlineService, useValue: network },
      ],
    });
    api = TestBed.inject(OnboardingApiService);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => {
    consoleSpy.mockRestore();
    http.verify();
  });

  it("posts one product using exact backend field names, with the default tax treatment and no client status", async () => {
    const value: ProductFormValue = {
      name: " Tea ",
      sku: " ",
      barcode: "012345",
      pctCode: "0902",
      description: "",
      unitPrice: "10.25",
      stockQuantity: "5",
      unitsOfMeasureId: "unit-1",
      taxClassification: "STANDARD_RATED",
      retailPrice: "",
      salesTaxRate: "",
      sroScheduleNo: "",
      sroItemSerialNo: "",
      status: "ACTIVE",
    };
    const result = api.createProduct(value);
    const request = http.expectOne(`${base}/api/products`);
    expect(request.request.method).toBe("POST");
    expect(request.request.body).toEqual({
      name: "Tea",
      sku: null,
      barCode: "012345",
      pctCode: "0902",
      description: null,
      unitPrice: "10.25",
      stockQuantity: "5",
      unitOfMeasureId: "unit-1",
      taxClassification: "STANDARD_RATED",
      retailPrice: null,
      salesTaxRate: null,
      sroScheduleNo: null,
      sroItemSerialNo: null,
    });
    request.flush({
      id: "p1",
      name: "Tea",
      barCode: "012345",
      unitOfMeasureId: "unit-1",
      unitPrice: 10.25,
      stockQuantity: 5,
      createdAt: "2026-10-14",
    });
    expect(await result).toEqual(
      expect.objectContaining({
        id: "p1",
        barcode: "012345",
        unitsOfMeasureId: "unit-1",
        unitPrice: "10.25",
        stockQuantity: "5",
        dateCreated: "2026-10-14",
      }),
    );
  });

  it("loads active units from the backend", async () => {
    const result = api.units();
    http
      .expectOne(`${base}/api/units-of-measure?page=0&size=100&isActive=true`)
      .flush({
        content: [{ id: "u1", name: "Each", code: "EA" }],
        totalPages: 1,
      });
    expect(await result).toEqual([{ id: "u1", name: "Each", code: "EA" }]);
  });

  it("does not make or queue requests offline", async () => {
    online.set(false);
    await expect(
      api.createProduct({
        name: "Tea",
        sku: "",
        barcode: "",
        pctCode: "0902",
        description: "",
        unitPrice: "1",
        stockQuantity: "1",
        unitsOfMeasureId: "unit-1",
        taxClassification: "STANDARD_RATED",
        retailPrice: "",
        salesTaxRate: "",
        sroScheduleNo: "",
        sroItemSerialNo: "",
        status: "ACTIVE",
      }),
    ).rejects.toThrow("offline");
    await expect(api.products()).rejects.toThrow("offline");
    await expect(api.units()).rejects.toThrow("offline");
    http.expectNone(() => true);
  });

  it("loads all product pages directly", async () => {
    const result = api.products();
    http.expectOne(`${base}/api/products?page=0&size=100`).flush({
      content: [
        {
          id: "p1",
          name: "Tea",
          unitOfMeasureId: "u1",
          unitPrice: 1,
          stockQuantity: 2,
          createdAt: "2026-10-14",
        },
      ],
      totalPages: 2,
    });
    await Promise.resolve();
    http.expectOne(`${base}/api/products?page=1&size=100`).flush({
      content: [
        {
          id: "p2",
          name: "Milk",
          unitOfMeasureId: "u1",
          unitPrice: 3,
          stockQuantity: 4,
          createdAt: "2026-10-14",
        },
      ],
      totalPages: 2,
    });
    expect((await result).map((product) => product.id)).toEqual(["p1", "p2"]);
  });

  it("surfaces backend validation failures", async () => {
    const result = api.createProduct({
      name: "Duplicate",
      sku: "",
      barcode: "",
      pctCode: "0902",
      description: "",
      unitPrice: "1",
      stockQuantity: "1",
      unitsOfMeasureId: "unit-1",
      taxClassification: "STANDARD_RATED",
      retailPrice: "",
      salesTaxRate: "",
      sroScheduleNo: "",
      sroItemSerialNo: "",
      status: "ACTIVE",
    });
    http
      .expectOne(`${base}/api/products`)
      .flush(
        { message: "Product already exists" },
        { status: 409, statusText: "Conflict" },
      );
    await expect(result).rejects.toThrow("Product already exists");
  });
});
