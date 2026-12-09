import { provideHttpClient } from "@angular/common/http";
import {
  HttpTestingController,
  provideHttpClientTesting,
} from "@angular/common/http/testing";
import { TestBed } from "@angular/core/testing";

import { environment } from "../../../../environments/environment";
import { FbrReadiness, StoreFbrSettings } from "../models/fbr-settings.model";
import { FbrSettingsApiService } from "./fbr-settings-api.service";

describe("FbrSettingsApiService", () => {
  let api: FbrSettingsApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(FbrSettingsApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it("fetches store FBR settings from /api/store/fbr-settings", () => {
    const mockSettings: StoreFbrSettings = {
      id: "fbr-settings-1",
      storeId: "store-1",
      sellerProvinceCode: "PB",
      registrationStatus: "REGISTERED",
      businessActivity: "RETAIL",
      sector: "FAST_MOVING_CONSUMER_GOODS",
      defaultSaleTypeId: "Standard Rate",
      onboardingStatus: "IN_PROGRESS",
      onboardingStep: 2,
      reportingEnabled: false,
      dispatchGeneration: 1,
      configVersion: 1,
      environment: "SANDBOX",
      integrationProvider: "DIRECT_FBR",
      assignedScenarioIds: null,
      defaultCustomerId: null,
      lastDisableConfigVersion: null,
      readinessChecksJson: null,
      createdAt: "2026-11-01T00:00:00Z",
      updatedAt: "2026-11-01T00:00:00Z",
    };

    const next = jest.fn();
    api.getSettings().subscribe(next);

    const req = http.expectOne(
      `${environment.apiBaseUrl}/api/store/fbr-settings`,
    );
    expect(req.request.method).toBe("GET");
    req.flush(mockSettings);
    expect(next).toHaveBeenCalledWith(mockSettings);
  });

  it("patches store FBR settings via PATCH /api/store/fbr-settings", () => {
    const updateReq = {
      onboardingStep: 3,
      businessActivity: "WHOLESALE",
      expectedVersion: 1,
    };
    const mockUpdated: StoreFbrSettings = {
      id: "fbr-settings-1",
      storeId: "store-1",
      sellerProvinceCode: "PB",
      registrationStatus: "REGISTERED",
      businessActivity: "WHOLESALE",
      sector: "FAST_MOVING_CONSUMER_GOODS",
      defaultSaleTypeId: "Standard Rate",
      onboardingStatus: "IN_PROGRESS",
      onboardingStep: 3,
      reportingEnabled: false,
      dispatchGeneration: 1,
      configVersion: 2,
      environment: "SANDBOX",
      integrationProvider: "DIRECT_FBR",
      assignedScenarioIds: null,
      defaultCustomerId: null,
      lastDisableConfigVersion: null,
      readinessChecksJson: null,
      createdAt: "2026-11-01T00:00:00Z",
      updatedAt: "2026-11-01T00:00:00Z",
    };

    const next = jest.fn();
    api.updateSettings(updateReq).subscribe(next);

    const req = http.expectOne(
      `${environment.apiBaseUrl}/api/store/fbr-settings`,
    );
    expect(req.request.method).toBe("PATCH");
    expect(req.request.body).toEqual(updateReq);
    req.flush(mockUpdated);
    expect(next).toHaveBeenCalledWith(mockUpdated);
  });

  it("fetches FBR readiness checklist via GET /api/store/fbr-readiness", () => {
    const mockReadiness: FbrReadiness = {
      legalDetailsComplete: true,
      profileSelected: true,
      catalogMapped: true,
      buyerCaptureReady: true,
      credentialBound: true,
      environment: "SANDBOX",
      overallReady: true,
      actionableItems: [],
    };

    const next = jest.fn();
    api.getReadiness().subscribe(next);

    const req = http.expectOne(
      `${environment.apiBaseUrl}/api/store/fbr-readiness`,
    );
    expect(req.request.method).toBe("GET");
    req.flush(mockReadiness);
    expect(next).toHaveBeenCalledWith(mockReadiness);
  });
});
