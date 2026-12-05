import { TestBed } from "@angular/core/testing";
import { signal } from "@angular/core";
import { provideRouter } from "@angular/router";
import { AppComponent } from "./app.component";
import { AuthService } from "./core/auth/auth.service";
import { AuthenticatedUser } from "./core/auth/auth.model";
import { OnboardingProgressService } from "./core/onboarding/onboarding-progress.service";
import { UpdaterService } from "./core/updater/updater.service";
import { environment } from "../environments/environment";
import { FbrRegistrationService } from "./features/store/fbr-registration.service";

describe("AppComponent", () => {
  const logout = jest.fn();
  const fbrRegistered = signal(true);
  const user = signal<AuthenticatedUser>({
    id: "cashier",
    name: "Cashier",
    email: "cashier@example.com",
    role: "CASHIER",
    status: "ACTIVE",
    storeId: "store",
  });

  beforeEach(async () => {
    logout.mockReset().mockResolvedValue(undefined);
    fbrRegistered.set(true);
    localStorage.clear();
    user.set({
      id: "cashier",
      name: "Cashier",
      email: "cashier@example.com",
      role: "CASHIER",
      status: "ACTIVE",
      storeId: "store",
    });
    await TestBed.configureTestingModule({
      imports: [AppComponent],
      providers: [
        provideRouter([]),
        {
          provide: FbrRegistrationService,
          useValue: { registered: fbrRegistered },
        },
        {
          provide: AuthService,
          useValue: {
            isAuthenticated: signal(true),
            user,
            logout,
          },
        },
      ],
    }).compileComponents();
  });

  it("should create the app", () => {
    const fixture = TestBed.createComponent(AppComponent);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  it("omits the day/date and Help while retaining profile and sign out", () => {
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    const header: HTMLElement = fixture.nativeElement.querySelector(".topbar");
    expect(header.querySelector(".topbar-date")).toBeNull();
    expect(header.textContent).not.toContain("Help");
    expect(header.textContent).toContain("Cashier");
    expect(header.querySelector("app-online-indicator")).not.toBeNull();
    const signOut = header.querySelector<HTMLButtonElement>(".sign-out-button");
    expect(signOut?.textContent).toContain("Sign out");
    signOut?.click();
    expect(logout).toHaveBeenCalledTimes(1);
  });

  it("exposes the development Test Scan screen in navigation", () => {
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    const link: HTMLAnchorElement = fixture.nativeElement.querySelector(
      'a[href="/dev/test-scan"]',
    );
    expect(link?.textContent).toContain("Test Scan");
    const receipt: HTMLAnchorElement = fixture.nativeElement.querySelector(
      'a[href="/dev/receipt-preview"]',
    );
    expect(receipt?.textContent).toContain("Receipt Preview");
  });

  it("organizes sidebar navigation into categories with subcategories", () => {
    user.update((current) => ({ ...current, role: "OWNER" }));
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();

    const categoryHeaders = fixture.nativeElement.querySelectorAll(
      ".nav-category-header",
    );
    const headerTexts = Array.from(categoryHeaders).map((h) =>
      (h as HTMLElement).textContent?.trim(),
    );
    expect(headerTexts).toEqual(
      expect.arrayContaining([
        expect.stringContaining("Sales"),
        expect.stringContaining("Products"),
        // [DEFERRED_BETA_RETAIL] Contacts deferred for retail beta
        // expect.stringContaining("Contacts"),
        expect.stringContaining("Store settings"),
        expect.stringContaining("Testing Pages"),
      ]),
    );

    // Testing Pages subcategories
    const testingCategory =
      fixture.nativeElement.querySelector("#category-testing");
    expect(
      testingCategory.querySelector('a[href="/receipts"]')?.textContent,
    ).toContain("Receipts & print jobs");
    expect(
      testingCategory.querySelector('a[href="/dev/test-scan"]')?.textContent,
    ).toContain("Test Scan");
    expect(
      testingCategory.querySelector('a[href="/dev/receipt-preview"]')
        ?.textContent,
    ).toContain("Receipt Preview");

    // Store settings subcategories for owner
    const storeCategory = fixture.nativeElement.querySelector(
      "#category-store-settings",
    );
    expect(
      storeCategory.querySelector('a[href="/store-settings"]')?.textContent,
    ).toContain("Store details");
    expect(
      storeCategory.querySelector('a[href="/users"]')?.textContent,
    ).toContain("Staff");
  });

  it("shows FBR Tax & Reports only to FBR-registered stores", () => {
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector("#category-reports")).not.toBeNull();
    expect(fixture.nativeElement.textContent).toContain("FBR Tax & Reports");

    fbrRegistered.set(false);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector("#category-reports")).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain("FBR Tax & Reports");
  });

  it("has categories closed by default and toggles them on header click", () => {
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();

    const salesCategory: HTMLElement =
      fixture.nativeElement.querySelector("#category-sales");
    const inventoryCategory: HTMLElement = fixture.nativeElement.querySelector(
      "#category-inventory",
    );
    // [DEFERRED_BETA_RETAIL] Contacts deferred for retail beta
    // const contactsCategory: HTMLElement =
    //   fixture.nativeElement.querySelector("#category-contacts");
    const testingCategory: HTMLElement =
      fixture.nativeElement.querySelector("#category-testing");

    // All categories closed by default
    expect(salesCategory.hidden).toBe(true);
    expect(inventoryCategory.hidden).toBe(true);
    // [DEFERRED_BETA_RETAIL] Contacts deferred for retail beta
    // expect(contactsCategory.hidden).toBe(true);
    expect(testingCategory.hidden).toBe(true);

    const salesHeader: HTMLButtonElement = fixture.nativeElement.querySelector(
      '.nav-category-header[aria-controls="category-sales"]',
    );
    expect(salesHeader.getAttribute("aria-expanded")).toBe("false");

    salesHeader.click();
    fixture.detectChanges();

    expect(salesCategory.hidden).toBe(false);
    expect(salesHeader.getAttribute("aria-expanded")).toBe("true");

    salesHeader.click();
    fixture.detectChanges();
    expect(salesCategory.hidden).toBe(true);
    expect(salesHeader.getAttribute("aria-expanded")).toBe("false");
  });

  it("hides Store settings category from cashiers", () => {
    user.update((current) => ({ ...current, role: "CASHIER" }));
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();

    expect(
      fixture.nativeElement.querySelector(
        'button[aria-controls="category-store-settings"]',
      ),
    ).toBeNull();
    expect(
      fixture.nativeElement.querySelector('a[href="/store-settings"]'),
    ).toBeNull();
    expect(fixture.nativeElement.querySelector('a[href="/users"]')).toBeNull();
  });

  it("keeps storeless signup cashiers and newly promoted owners on setup navigation", () => {
    user.update((current) => ({ ...current, storeId: null }));
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('a[href="/onboarding"]'),
    ).not.toBeNull();
    expect(
      fixture.nativeElement.querySelector('.navigation a[href="/sell"]'),
    ).toBeNull();
    const progress = TestBed.inject(OnboardingProgressService);
    progress.save(0);
    user.update((current) => ({ ...current, role: "OWNER", storeId: "store" }));
    progress.save(1);
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('a[href="/onboarding"]'),
    ).not.toBeNull();
    expect(
      fixture.nativeElement.querySelector('.navigation a[href="/sell"]'),
    ).toBeNull();
  });

  it("omits Test Scan navigation in production", () => {
    const originalProduction = environment.production;
    environment.production = true;
    try {
      const fixture = TestBed.createComponent(AppComponent);
      fixture.detectChanges();
      expect(
        fixture.nativeElement.querySelector('a[href="/dev/test-scan"]'),
      ).toBeNull();
      expect(
        fixture.nativeElement.querySelector('a[href="/dev/receipt-preview"]'),
      ).toBeNull();
    } finally {
      environment.production = originalProduction;
    }
  });

  it("renders update badge when update is available and opens dialog on click", () => {
    const updater = TestBed.inject(UpdaterService);
    updater.status.set("available");
    updater.availableUpdate.set({
      version: "0.2.0",
      currentVersion: "0.1.0",
      date: "2026-11-22T00:00:00Z",
      body: "Release 0.2.0",
    });
    const openSpy = jest.spyOn(updater, "openUpdateDialog").mockImplementation();

    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();

    const updateBtn: HTMLElement | null =
      fixture.nativeElement.querySelector(".update-badge");
    expect(updateBtn).not.toBeNull();
    expect(updateBtn?.textContent).toContain("Update v0.2.0");

    updateBtn?.click();
    expect(openSpy).toHaveBeenCalled();
  });
});
