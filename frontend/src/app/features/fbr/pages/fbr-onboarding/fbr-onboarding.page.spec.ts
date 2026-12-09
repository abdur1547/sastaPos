import { TestBed } from "@angular/core/testing";
import { MatSnackBar } from "@angular/material/snack-bar";
import { Router, provideRouter } from "@angular/router";
import { of, throwError } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { OnlineService } from "../../../../core/network/online.service";
import { Store } from "../../../store/store.model";
import { StoreApiService } from "../../../store/store-api.service";
import {
  FbrReadiness,
  StoreFbrSettings,
} from "../../models/fbr-settings.model";
import { FbrSettingsApiService } from "../../services/fbr-settings-api.service";
import { FbrOnboardingPage } from "./fbr-onboarding.page";

const MOCK_STORE: Store = {
  id: "store-uuid-1",
  name: "Lahore Central Wholesale",
  ntn: "1234567",
  address: "Shop 12, Main Market, Lahore",
  currencyCode: "PKR",
  timezone: "Asia/Karachi",
  status: "ACTIVE",
  sellerProvinceCode: "PB",
  salesTaxRegistrationStatus: "REGISTERED",
  strn: "0102030405060",
  storeSettings: {
    id: "settings-uuid-1",
    invoicePrefix: "INV-",
    invoiceNumberStart: 1,
    nextInvoiceNumber: 100,
    receiptFooter: "Fiscal Compliant",
  },
};

const MOCK_SETTINGS: StoreFbrSettings = {
  id: "fbr-settings-1",
  storeId: "store-uuid-1",
  sellerProvinceCode: "PB",
  registrationStatus: "REGISTERED",
  businessActivity: "WHOLESALE",
  sector: "FAST_MOVING_CONSUMER_GOODS",
  defaultSaleTypeId: "Standard Rate",
  onboardingStatus: "IN_PROGRESS",
  onboardingStep: 1,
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

const MOCK_READINESS: FbrReadiness = {
  legalDetailsComplete: true,
  profileSelected: true,
  catalogMapped: true,
  buyerCaptureReady: true,
  credentialBound: true,
  environment: "SANDBOX",
  overallReady: true,
  actionableItems: [],
};

describe("FbrOnboardingPage", () => {
  let page: FbrOnboardingPage;
  let fbrApi: {
    getSettings: jest.Mock;
    updateSettings: jest.Mock;
    getReadiness: jest.Mock;
    bindCredential: jest.Mock;
  };
  let storeApi: {
    getStore: jest.Mock;
    updateStore: jest.Mock;
  };
  let snackBar: { open: jest.Mock };
  let auth: { user: jest.Mock };
  let onlineService: { online: jest.Mock };
  let router: Router;

  beforeEach(async () => {
    fbrApi = {
      getSettings: jest.fn().mockReturnValue(of(MOCK_SETTINGS)),
      updateSettings: jest
        .fn()
        .mockReturnValue(of({ ...MOCK_SETTINGS, configVersion: 2 })),
      getReadiness: jest.fn().mockReturnValue(of(MOCK_READINESS)),
      bindCredential: jest
        .fn()
        .mockReturnValue(of({ id: "cred-1", active: true })),
    };
    storeApi = {
      getStore: jest.fn().mockReturnValue(of(MOCK_STORE)),
      updateStore: jest.fn().mockReturnValue(of(MOCK_STORE)),
    };
    snackBar = { open: jest.fn() };
    auth = {
      user: jest.fn().mockReturnValue({ role: "OWNER", username: "owner1" }),
    };
    onlineService = { online: jest.fn().mockReturnValue(true) };

    await TestBed.configureTestingModule({
      imports: [FbrOnboardingPage],
      providers: [
        provideRouter([]),
        { provide: FbrSettingsApiService, useValue: fbrApi },
        { provide: StoreApiService, useValue: storeApi },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: AuthService, useValue: auth },
        { provide: OnlineService, useValue: onlineService },
      ],
    }).compileComponents();

    router = TestBed.inject(Router);
    jest.spyOn(router, "navigate").mockResolvedValue(true);

    const fixture = TestBed.createComponent(FbrOnboardingPage);
    page = fixture.componentInstance;
    await page.load();
  });

  it("loads store, settings, and readiness, starting at persisted step", () => {
    expect(page.loading()).toBe(false);
    expect(page.currentStep()).toBe(1);
    expect(page.store()).toEqual(MOCK_STORE);
    expect(page.fbrSettings()).toEqual(MOCK_SETTINGS);
    expect(page.readiness()).toEqual(MOCK_READINESS);
    expect(page.isOwner()).toBe(true);
    expect(page.isActivated()).toBe(false);
  });

  it("resumes wizard at persisted onboardingStep from backend", async () => {
    fbrApi.getSettings.mockReturnValue(
      of({ ...MOCK_SETTINGS, onboardingStep: 4 }),
    );
    await page.load();
    expect(page.currentStep()).toBe(4);
  });

  it("advances from step 1 to step 2 and persists onboardingStep", async () => {
    page.currentStep.set(1);
    await page.saveAndContinue();

    expect(fbrApi.updateSettings).toHaveBeenCalledWith({
      onboardingStep: 2,
      onboardingStatus: "IN_PROGRESS",
      expectedVersion: 1,
    });
    expect(page.currentStep()).toBe(2);
  });

  it("validates step 2 fields and does not advance when required legal fields are missing", async () => {
    page.currentStep.set(2);
    page.legalForm.controls.name.setValue("");
    page.legalForm.controls.ntn.setValue("");

    await page.saveAndContinue();

    expect(page.legalForm.invalid).toBe(true);
    expect(page.currentStep()).toBe(2);
    expect(storeApi.updateStore).not.toHaveBeenCalled();
  });

  it("saves legal profile and advances from step 2 to step 3 when valid", async () => {
    page.currentStep.set(2);
    page.legalForm.controls.name.setValue("Updated Store Name");
    page.legalForm.controls.ntn.setValue("765-4321");
    page.legalForm.controls.address.setValue("Mall Road, Lahore");
    page.legalForm.controls.sellerProvinceCode.setValue("PB");
    page.legalForm.controls.salesTaxRegistrationStatus.setValue("REGISTERED");
    page.legalForm.controls.strn.setValue("01-02-0304-050-61");

    await page.saveAndContinue();

    expect(storeApi.updateStore).toHaveBeenCalledWith(
      expect.objectContaining({
        name: "Updated Store Name",
        ntn: "7654321",
        address: "Mall Road, Lahore",
        salesTaxRegistrationStatus: "REGISTERED",
        strn: "0102030405061",
      }),
    );
    expect(fbrApi.updateSettings).toHaveBeenCalledWith({
      sellerProvinceCode: "PB",
      registrationStatus: "REGISTERED",
      onboardingStep: 3,
      onboardingStatus: "IN_PROGRESS",
      expectedVersion: 1,
    });
    expect(page.currentStep()).toBe(3);
  });

  it("advances from step 3 to step 4 when profile form is valid", async () => {
    page.currentStep.set(3);
    page.profileForm.controls.businessActivity.setValue("RETAIL");
    page.profileForm.controls.sector.setValue("TEXTILES");
    page.profileForm.controls.defaultSaleTypeId.setValue("Goods at standard rate");

    await page.saveAndContinue();

    expect(fbrApi.updateSettings).toHaveBeenCalledWith({
      businessActivity: "RETAIL",
      sector: "TEXTILES",
      defaultSaleTypeId: "Goods at standard rate",
      onboardingStep: 4,
      onboardingStatus: "IN_PROGRESS",
      expectedVersion: 1,
    });
    expect(page.currentStep()).toBe(4);
  });

  it("advances through catalog mapping (step 4) and buyer capture (step 5)", async () => {
    page.currentStep.set(4);
    await page.saveAndContinue();
    expect(page.currentStep()).toBe(5);

    await page.saveAndContinue();
    expect(page.currentStep()).toBe(6);
    expect(fbrApi.getReadiness).toHaveBeenCalledTimes(2); // once at load, once at step 5->6
  });

  it("advances from readiness checks (step 6) to activation (step 7)", async () => {
    page.currentStep.set(6);
    await page.saveAndContinue();

    expect(fbrApi.updateSettings).toHaveBeenCalledWith({
      onboardingStep: 7,
      onboardingStatus: "COMPLETED",
      expectedVersion: 1,
    });
    expect(page.currentStep()).toBe(7);
  });

  it("enforces acknowledgments on step 7 before enabling activation", async () => {
    page.currentStep.set(7);
    page.activationForm.controls.acknowledgeOfflineContinuity.setValue(false);
    page.activationForm.controls.acknowledgeNoAutoRetry.setValue(true);
    page.activationForm.controls.acknowledgeProvisionalReceipts.setValue(true);

    await page.saveAndContinue();

    expect(page.activationForm.invalid).toBe(true);
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it("activates reporting on step 7 when acknowledgments are verified", async () => {
    page.currentStep.set(7);
    page.activationForm.controls.acknowledgeOfflineContinuity.setValue(true);
    page.activationForm.controls.acknowledgeNoAutoRetry.setValue(true);
    page.activationForm.controls.acknowledgeProvisionalReceipts.setValue(true);
    page.activationForm.controls.enableReporting.setValue(true);

    await page.saveAndContinue();

    expect(fbrApi.updateSettings).toHaveBeenCalledWith({
      reportingEnabled: true,
      onboardingStatus: "ACTIVATED",
      onboardingStep: 7,
      expectedVersion: 1,
    });
    expect(snackBar.open).toHaveBeenCalledWith(
      expect.stringContaining("successfully configured and activated"),
      "OK",
      expect.any(Object),
    );
    expect(router.navigate).toHaveBeenCalledWith(["/sales"]);
  });

  it("handles backend errors during step persistence gracefully", async () => {
    page.currentStep.set(1);
    fbrApi.updateSettings.mockReturnValue(
      throwError(() => new Error("Optimistic locking conflict (409)")),
    );

    await page.saveAndContinue();

    expect(page.error()).toBe("Optimistic locking conflict (409)");
    expect(page.saving()).toBe(false);
  });

  it("allows direct navigation to any step via goToStep", () => {
    page.goToStep(5);
    expect(page.currentStep()).toBe(5);

    page.goToStep(2);
    expect(page.currentStep()).toBe(2);

    page.goToStep(99); // invalid target
    expect(page.currentStep()).toBe(2);
  });

  it("resolves selected fiscal sale type with description and practical examples", () => {
    page.profileForm.controls.defaultSaleTypeId.setValue("Third Schedule Goods");
    const option = page.getSelectedSaleType();
    expect(option).toBeDefined();
    expect(option?.label).toContain("Third Schedule Goods");
    expect(option?.description).toContain("Maximum Retail Price (MRP)");
    expect(option?.example).toContain("Packaged beverages");
  });

  it("binds custom vault credentials and refreshes readiness status", async () => {
    page.credentialForm.controls.bearerToken.setValue("new-pral-custom-token");
    page.credentialForm.controls.environment.setValue("SANDBOX");

    await page.bindCustomCredential();

    expect(fbrApi.bindCredential).toHaveBeenCalledWith({
      bearerToken: "new-pral-custom-token",
      environment: "SANDBOX",
    });
    expect(snackBar.open).toHaveBeenCalledWith(
      expect.stringContaining("provisioned in vault"),
      "OK",
      expect.any(Object),
    );
    expect(page.credentialSuccess()).toContain("successfully bound");
  });

  it("toggles reporting enabled and paused state cleanly", async () => {
    fbrApi.updateSettings.mockReturnValue(
      of({ ...MOCK_SETTINGS, reportingEnabled: true, configVersion: 2 }),
    );

    await page.toggleReporting();

    expect(fbrApi.updateSettings).toHaveBeenCalledWith({
      reportingEnabled: true,
      expectedVersion: 1,
    });
    expect(snackBar.open).toHaveBeenCalledWith(
      expect.stringContaining("resumed"),
      "OK",
      expect.any(Object),
    );
  });
});
