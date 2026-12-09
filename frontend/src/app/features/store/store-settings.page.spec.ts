import { TestBed } from "@angular/core/testing";
import { provideRouter } from "@angular/router";
import { MatDialog } from "@angular/material/dialog";
import { MatSnackBar } from "@angular/material/snack-bar";
import { Subject, of, throwError } from "rxjs";

import { AuthService } from "../../core/auth/auth.service";
import { OnlineService } from "../../core/network/online.service";
import { ApiError } from "../../core/http/api-error.model";
import { StoreApiService } from "./store-api.service";
import { StoreSettingsPage } from "./store-settings.page";
import { FbrSettingsApiService } from "../fbr/services/fbr-settings-api.service";
import { Store, StoreSettings } from "./store.model";

const STORE_SETTINGS: StoreSettings = {
  id: "settings-1",
  invoicePrefix: "INV",
  invoiceNumberStart: 1,
  nextInvoiceNumber: 42,
  receiptFooter: "Thank you",
};

const STORE: Store = {
  id: "store-1",
  name: "Downtown",
  ntn: "1234567",
  address: null,
  currencyCode: "PKR",
  timezone: "Asia/Karachi",
  status: "ACTIVE",
  storeSettings: STORE_SETTINGS,
};

class TestStoreSettingsPage extends StoreSettingsPage {
  readonly profile = this.profileForm;
  readonly invoices = this.settingsForm;
  readonly currentStore = this.store;
  readonly profileFailure = this.profileError;
  readonly settingsFailure = this.settingsError;
  readonly loadingFailure = this.loadError;
  readonly pending = this.saving;

  reload(): Promise<void> {
    return this.load();
  }
  saveDetails(): Promise<void> {
    return this.saveProfile();
  }
  saveInvoices(): Promise<void> {
    return this.saveSettings();
  }
  discardDetails(): void {
    this.resetProfile();
  }
  unload(event: BeforeUnloadEvent): void {
    this.beforeUnload(event);
  }
}

describe("StoreSettingsPage", () => {
  const api = {
    getStore: jest.fn(),
    updateStore: jest.fn(),
    updateSettings: jest.fn(),
  };
  const fbrApi = {
    getSettings: jest.fn().mockReturnValue(of(null)),
    updateSettings: jest.fn(),
  };
  const snackBar = { open: jest.fn() };
  const dialog = { open: jest.fn() };
  const auth = {
    isAuthenticated: jest.fn(),
    user: jest.fn().mockReturnValue(null),
  };
  let page: TestStoreSettingsPage;

  beforeEach(async () => {
    jest.resetAllMocks();
    api.getStore.mockReturnValue(of(STORE));
    api.updateStore.mockReturnValue(of(STORE));
    api.updateSettings.mockReturnValue(of(STORE_SETTINGS));
    fbrApi.getSettings.mockReturnValue(of(null));
    auth.isAuthenticated.mockReturnValue(true);
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    TestBed.configureTestingModule({
      imports: [StoreSettingsPage],
      providers: [
        provideRouter([]),
        { provide: StoreApiService, useValue: api },
        { provide: FbrSettingsApiService, useValue: fbrApi },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: MatDialog, useValue: dialog },
        { provide: AuthService, useValue: auth },
      ],
    });
    page = TestBed.runInInjectionContext(() => new TestStoreSettingsPage());
    await page.reload();
  });

  it("loads existing server values and starts with clean forms", () => {
    expect(page.profile.getRawValue()).toEqual({
      name: "Downtown",
      ntn: "1234567",
      address: "",
      currencyCode: "PKR",
      timezone: "Asia/Karachi",
      status: "ACTIVE",
    });
    expect(page.invoices.controls.invoiceNumberStart.value).toBe(1);
    expect(page.profile.dirty).toBe(false);
    expect(page.invoices.dirty).toBe(false);
  });

  it("renders the online-only notice, server invoice number, and accessible forms", async () => {
    const fixture = TestBed.createComponent(StoreSettingsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;
    expect(element.textContent).toContain("Online only");
    // Shown exactly as it will be printed: {prefix}{number}.
    expect(element.textContent).toContain("Next invoice number: INV42");
    expect(element.textContent).not.toContain("read-only");
    expect(element.textContent).not.toContain(
      "Invoice and receipt settings up to date",
    );
    expect(element.textContent).toContain("FBR Digital Invoicing");
    expect(
      element.querySelector('a[routerLink="/fbr/onboarding"]'),
    ).not.toBeNull();
    expect(element.querySelectorAll("form")).toHaveLength(2);
    expect(
      element.querySelector('textarea[formControlName="receiptFooter"]'),
    ).not.toBeNull();
  });

  it("displays the internet required warning only when offline", async () => {
    const fixture = TestBed.createComponent(StoreSettingsPage);
    const network = TestBed.inject(OnlineService);
    network.online.set(true);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const element: HTMLElement = fixture.nativeElement;
    expect(element.textContent).not.toContain(
      "An internet connection is required. Changes are saved directly to the server and are not queued offline.",
    );

    network.online.set(false);
    fixture.detectChanges();
    expect(element.textContent).toContain(
      "An internet connection is required. Changes are saved directly to the server and are not queued offline.",
    );
  });

  it("renders internal sidebar sub-menu and switches visible section on click", async () => {
    const fixture = TestBed.createComponent(StoreSettingsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;

    // Verify separate internal sidebar and its three options
    const sidebar = element.querySelector(".settings-sidebar");
    expect(sidebar).not.toBeNull();

    const buttons =
      element.querySelectorAll<HTMLButtonElement>(".sub-menu-item");
    expect(buttons).toHaveLength(4);
    const buttonLabels = Array.from(buttons).map((btn) =>
      btn.textContent?.trim(),
    );
    expect(buttonLabels[0]).toContain("Store details");
    expect(buttonLabels[1]).toContain("Invoices & receipts");
    expect(buttonLabels[2]).toContain("FBR Digital Invoicing");
    expect(buttonLabels[3]).toContain("App updates");

    const detailsSection = element.querySelector<HTMLElement>(
      "#section-store-details",
    );
    const invoicesSection = element.querySelector<HTMLElement>(
      "#section-invoices-receipts",
    );
    const fbrSection = element.querySelector<HTMLElement>(
      "#section-fbr-digital-invoicing",
    );
    const updatesSection = element.querySelector<HTMLElement>(
      "#section-app-updates",
    );

    // Initially, Store details is selected and visible; others are hidden
    expect(buttons[0].classList.contains("is-active")).toBe(true);
    expect(buttons[0].getAttribute("aria-selected")).toBe("true");
    expect(detailsSection?.hidden).toBe(false);
    expect(invoicesSection?.hidden).toBe(true);
    expect(fbrSection?.hidden).toBe(true);
    expect(updatesSection?.hidden).toBe(true);

    // Click Invoices & receipts
    buttons[1].click();
    fixture.detectChanges();

    expect(buttons[1].classList.contains("is-active")).toBe(true);
    expect(buttons[1].getAttribute("aria-selected")).toBe("true");
    expect(buttons[0].classList.contains("is-active")).toBe(false);
    expect(detailsSection?.hidden).toBe(true);
    expect(invoicesSection?.hidden).toBe(false);
    expect(fbrSection?.hidden).toBe(true);
    expect(updatesSection?.hidden).toBe(true);

    // Click FBR Digital Invoicing
    buttons[2].click();
    fixture.detectChanges();

    expect(buttons[2].classList.contains("is-active")).toBe(true);
    expect(buttons[2].getAttribute("aria-selected")).toBe("true");
    expect(detailsSection?.hidden).toBe(true);
    expect(invoicesSection?.hidden).toBe(true);
    expect(fbrSection?.hidden).toBe(false);
    expect(updatesSection?.hidden).toBe(true);

    // Click App updates
    buttons[3].click();
    fixture.detectChanges();

    expect(buttons[3].classList.contains("is-active")).toBe(true);
    expect(buttons[3].getAttribute("aria-selected")).toBe("true");
    expect(detailsSection?.hidden).toBe(true);
    expect(invoicesSection?.hidden).toBe(true);
    expect(fbrSection?.hidden).toBe(true);
    expect(updatesSection?.hidden).toBe(false);

    // Click back to Store details
    buttons[0].click();
    fixture.detectChanges();

    expect(buttons[0].classList.contains("is-active")).toBe(true);
    expect(detailsSection?.hidden).toBe(false);
    expect(invoicesSection?.hidden).toBe(true);
    expect(fbrSection?.hidden).toBe(true);
  });

  it("shows unsaved indicator in internal sidebar when form is dirty", async () => {
    const fixture = TestBed.createComponent(StoreSettingsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const component = fixture.componentInstance;
    const element: HTMLElement = fixture.nativeElement;

    expect(element.querySelector(".unsaved-badge")).toBeNull();

    // Mark profile form dirty
    component["profileForm"].controls.name.setValue("Updated Store");
    component["profileForm"].controls.name.markAsDirty();
    fixture.detectChanges();

    const detailsButton = element.querySelector("#tab-store-details");
    expect(detailsButton?.querySelector(".unsaved-badge")).not.toBeNull();

    // Mark settings form dirty
    component["settingsForm"].controls.invoicePrefix.setValue("NEW-");
    component["settingsForm"].controls.invoicePrefix.markAsDirty();
    fixture.detectChanges();

    const invoicesButton = element.querySelector("#tab-invoices-receipts");
    expect(invoicesButton?.querySelector(".unsaved-badge")).not.toBeNull();
  });

  it("patches only changed details and preserves unsaved invoice edits", async () => {
    page.profile.controls.name.setValue("New name");
    page.profile.controls.name.markAsDirty();
    page.invoices.controls.receiptFooter.setValue("Unsaved footer");
    page.invoices.controls.receiptFooter.markAsDirty();
    api.updateStore.mockReturnValue(of({ ...STORE, name: "Server name" }));
    await page.saveDetails();
    expect(api.updateStore).toHaveBeenCalledWith({ name: "New name" });
    expect(page.profile.controls.name.value).toBe("Server name");
    expect(page.profile.dirty).toBe(false);
    expect(page.invoices.controls.receiptFooter.value).toBe("Unsaved footer");
    expect(page.invoices.dirty).toBe(true);
  });

  it("saves zero and empty strings, and uses the settings response without losing profile edits", async () => {
    page.profile.controls.name.setValue("Unsaved name");
    page.profile.controls.name.markAsDirty();
    page.invoices.controls.invoiceNumberStart.setValue(0);
    page.invoices.controls.invoiceNumberStart.markAsDirty();
    page.invoices.controls.receiptFooter.setValue("");
    page.invoices.controls.receiptFooter.markAsDirty();
    api.updateSettings.mockReturnValue(
      of({
        ...STORE_SETTINGS,
        invoiceNumberStart: 0,
        nextInvoiceNumber: 99,
        receiptFooter: "",
      }),
    );
    await page.saveInvoices();
    expect(api.updateSettings).toHaveBeenCalledWith({
      invoiceNumberStart: 0,
      receiptFooter: "",
    });
    expect(page.currentStore()?.storeSettings?.nextInvoiceNumber).toBe(99);
    expect(page.invoices.dirty).toBe(false);
    expect(page.profile.controls.name.value).toBe("Unsaved name");
    expect(page.profile.dirty).toBe(true);
  });

  it.each([null, -1, 1.5, 2147483648])(
    "rejects invalid invoice start %s",
    async (value) => {
      page.invoices.controls.invoiceNumberStart.setValue(value);
      page.invoices.controls.invoiceNumberStart.markAsDirty();
      await page.saveInvoices();
      expect(api.updateSettings).not.toHaveBeenCalled();
      expect(page.invoices.controls.invoiceNumberStart.touched).toBe(true);
    },
  );

  it("enforces Swagger string limits and accepts their exact boundaries", () => {
    for (const [control, maximum] of [
      [page.profile.controls.name, 255],
      [page.profile.controls.address, 1000],
      [page.profile.controls.currencyCode, 10],
      [page.profile.controls.timezone, 100],
      [page.invoices.controls.invoicePrefix, 50],
      [page.invoices.controls.receiptFooter, 1000],
    ] as const) {
      control.setValue("x".repeat(maximum));
      expect(control.valid).toBe(true);
      control.setValue("x".repeat(maximum + 1));
      expect(control.hasError("maxlength")).toBe(true);
    }
    page.invoices.controls.invoiceNumberStart.setValue(2147483647);
    expect(page.invoices.controls.invoiceNumberStart.valid).toBe(true);
  });

  it("accepts only a 7-digit NTN or 13-digit CNIC", () => {
    const ntn = page.profile.controls.ntn;
    for (const valid of ["", "1234567", "123-4567", "35202-1234567-1"]) {
      ntn.setValue(valid);
      expect(ntn.valid).toBe(true);
    }
    for (const invalid of ["123", "1234567-8", "ABC1234"]) {
      ntn.setValue(invalid);
      expect(ntn.hasError("taxId")).toBe(true);
    }
  });

  it("keeps edits on network failure and retries the same request successfully", async () => {
    page.invoices.controls.invoicePrefix.setValue("NEW");
    page.invoices.controls.invoicePrefix.markAsDirty();
    api.updateSettings.mockReturnValue(
      throwError(() => new ApiError("network", 0, "Cannot reach the server.")),
    );
    await page.saveInvoices();
    expect(page.settingsFailure()).toBe("Cannot reach the server.");
    expect(page.invoices.controls.invoicePrefix.value).toBe("NEW");
    expect(page.invoices.dirty).toBe(true);
    expect(snackBar.open).not.toHaveBeenCalled();
    api.updateSettings.mockReturnValue(
      of({ ...STORE_SETTINGS, invoicePrefix: "NEW" }),
    );
    await page.saveInvoices();
    expect(page.settingsFailure()).toBe("");
    expect(page.invoices.dirty).toBe(false);
  });

  it("maps backend field errors to their controls", async () => {
    page.profile.controls.timezone.setValue("invalid");
    page.profile.controls.timezone.markAsDirty();
    api.updateStore.mockReturnValue(
      throwError(
        () =>
          new ApiError("validation", 400, "Invalid timezone", null, [
            { property: "timezone", message: "Use an IANA timezone." },
          ]),
      ),
    );
    await page.saveDetails();
    expect(page.profile.controls.timezone.getError("server")).toBe(
      "Use an IANA timezone.",
    );
    expect(page.profile.controls.timezone.touched).toBe(true);
    expect(page.profile.dirty).toBe(true);
  });

  it("shows load failures and permits retry", async () => {
    api.getStore.mockReturnValue(
      throwError(() => new ApiError("server", 500, "Unavailable")),
    );
    await page.reload();
    expect(page.loadingFailure()).toBe("Unavailable");
    api.getStore.mockReturnValue(of(STORE));
    await page.reload();
    expect(page.loadingFailure()).toBe("");
  });

  it("does not duplicate requests or allow navigation while saving", async () => {
    const response = new Subject<StoreSettings>();
    api.updateSettings.mockReturnValue(response);
    page.invoices.controls.invoicePrefix.markAsDirty();
    const save = page.saveInvoices();
    expect(page.pending()).toBe("settings");
    await page.saveInvoices();
    expect(api.updateSettings).toHaveBeenCalledTimes(1);
    expect(await page.canLeave()).toBe(false);
    response.next(STORE_SETTINGS);
    response.complete();
    await save;
    expect(page.pending()).toBeNull();
  });

  it("requires confirmation to deactivate and retains edits when cancelled", async () => {
    page.profile.controls.status.setValue("INACTIVE");
    page.profile.controls.status.markAsDirty();
    dialog.open.mockReturnValue({ afterClosed: () => of(false) });
    await page.saveDetails();
    expect(dialog.open).toHaveBeenCalled();
    expect(api.updateStore).not.toHaveBeenCalled();
    expect(page.profile.dirty).toBe(true);
    expect(page.pending()).toBeNull();
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    api.updateStore.mockReturnValue(of({ ...STORE, status: "INACTIVE" }));
    await page.saveDetails();
    expect(api.updateStore).toHaveBeenCalledWith({ status: "INACTIVE" });
  });

  it("guards unsaved navigation but allows an expired session to redirect", async () => {
    expect(await page.canLeave()).toBe(true);
    page.profile.controls.name.markAsDirty();
    dialog.open.mockReturnValue({ afterClosed: () => of(false) });
    expect(await page.canLeave()).toBe(false);
    const event = new Event("beforeunload", { cancelable: true });
    page.unload(event as BeforeUnloadEvent);
    expect(event.defaultPrevented).toBe(true);
    auth.isAuthenticated.mockReturnValue(false);
    expect(await page.canLeave()).toBe(true);
  });

  it("discards only the selected section", () => {
    page.profile.controls.name.setValue("Edit");
    page.profile.controls.name.markAsDirty();
    page.invoices.controls.receiptFooter.markAsDirty();
    page.discardDetails();
    expect(page.profile.controls.name.value).toBe(STORE.name);
    expect(page.profile.dirty).toBe(false);
    expect(page.invoices.dirty).toBe(true);
  });

  it("previews the next invoice number from unsaved prefix and starting number edits", async () => {
    const fixture = TestBed.createComponent(StoreSettingsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const preview = () =>
      root.querySelector('[data-testid="next-invoice-preview"]')?.textContent;
    const type = (selector: string, value: string) => {
      const input = root.querySelector<HTMLInputElement>(selector)!;
      input.value = value;
      input.dispatchEvent(new Event("input"));
      fixture.detectChanges();
    };
    expect(preview()).toContain("INV42");
    type('app-form-field[label="Invoice prefix"] input', "SALE-");
    expect(preview()).toContain("SALE-42");
    type('input[formControlName="invoiceNumberStart"]', "1000");
    expect(preview()).toContain("SALE-1000");
  });

  it("prefills onboarding suggestions, saves them, then emits completion", async () => {
    api.getStore.mockReturnValue(
      of({
        ...STORE,
        storeSettings: {
          ...STORE_SETTINGS,
          invoicePrefix: null,
          receiptFooter: null,
        },
      }),
    );
    const fixture = TestBed.createComponent(StoreSettingsPage);
    fixture.componentRef.setInput("onboarding", true);
    const completed = jest.fn();
    fixture.componentInstance.completed.subscribe(completed);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(
      root.querySelector<HTMLInputElement>(
        'app-form-field[label="Invoice prefix"] input',
      )?.value,
    ).toBe("INV-");
    expect(
      root.querySelector<HTMLTextAreaElement>(
        'textarea[formControlName="receiptFooter"]',
      )?.value,
    ).toBe("Thank you for shopping with us!");
    // Only invoices & receipts: no store details form or settings sub-navigation.
    expect(root.querySelector(".settings-sidebar")).toBeNull();
    expect(root.querySelector("#section-store-details")).toBeNull();
    expect(root.querySelectorAll("form")).toHaveLength(1);
    expect(
      root.querySelector('[data-testid="next-invoice-preview"]')?.textContent,
    ).toContain("INV-42");
    const button = Array.from(
      root.querySelectorAll<HTMLButtonElement>("button"),
    ).find((element) => element.textContent?.includes("continue"))!;
    button.click();
    await fixture.whenStable();
    await Promise.resolve();
    expect(api.updateSettings).toHaveBeenCalledWith({
      invoicePrefix: "INV-",
      receiptFooter: "Thank you for shopping with us!",
    });
    expect(completed).toHaveBeenCalledTimes(1);
  });

  it("does not advance onboarding when settings fail to save", async () => {
    api.getStore.mockReturnValue(
      of({
        ...STORE,
        storeSettings: { ...STORE_SETTINGS, invoicePrefix: null },
      }),
    );
    api.updateSettings.mockReturnValue(
      throwError(() => new ApiError("server", 500, "Unable to save")),
    );
    const fixture = TestBed.createComponent(StoreSettingsPage);
    fixture.componentRef.setInput("onboarding", true);
    const completed = jest.fn();
    fixture.componentInstance.completed.subscribe(completed);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll<HTMLButtonElement>("button"))
      .find((element) => element.textContent?.includes("continue"))!
      .click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(completed).not.toHaveBeenCalled();
    expect(root.textContent).toContain("Unable to save");
  });
});
