import {
  ChangeDetectionStrategy,
  Component,
  HostListener,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal,
} from "@angular/core";
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from "@angular/forms";
import { ActivatedRoute, RouterLink } from "@angular/router";
import { DatePipe } from "@angular/common";
import { MatButtonModule } from "@angular/material/button";
import { MatDialog } from "@angular/material/dialog";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatProgressBarModule } from "@angular/material/progress-bar";
import { MatSelectModule } from "@angular/material/select";
import { MatSnackBar } from "@angular/material/snack-bar";
import { toSignal } from "@angular/core/rxjs-interop";
import { firstValueFrom, startWith } from "rxjs";

import { AuthService } from "../../core/auth/auth.service";
import { OnlineService } from "../../core/network/online.service";
import { UpdaterService } from "../../core/updater/updater.service";
import { applyApiError } from "../../core/http/api-form-error";
import { FormAlertComponent } from "../../shared/components/form-alert/form-alert.component";
import { FormFieldComponent } from "../../shared/components/form-field/form-field.component";
import { StoreApiService } from "./store-api.service";
import { StoreRepository } from "./store.repository";
import { StoreFbrSettings } from "../fbr/models/fbr-settings.model";
import { FbrSettingsApiService } from "../fbr/services/fbr-settings-api.service";
import {
  StoreConfirmDialogComponent,
  StoreConfirmDialogData,
} from "./store-confirm-dialog.component";
import {
  Store,
  StoreSettings,
  StoreStatus,
  UpdateStoreRequest,
  UpdateStoreSettingsRequest,
} from "./store.model";
import { normalizeTaxId, taxIdValidator } from "../../shared/tax/tax-ids";

export type StoreSettingsSection = "details" | "invoices" | "fbr" | "updates";

@Component({
  selector: "app-store-settings-page",
  imports: [
    DatePipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    FormAlertComponent,
    FormFieldComponent,
  ],
  templateUrl: "./store-settings.page.html",
  host: { class: "grid max-w-[1080px] mx-auto gap-5" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StoreSettingsPage implements OnInit {
  readonly onboarding = input(false);
  readonly section = input<StoreSettingsSection | null>(null);
  readonly completed = output<void>();
  protected readonly network = inject(OnlineService);
  private readonly api = inject(StoreApiService);
  private readonly storeRepository = inject(StoreRepository);
  private readonly fbrApi = inject(FbrSettingsApiService);
  private readonly auth = inject(AuthService);
  protected readonly updater = inject(UpdaterService);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly route = inject(ActivatedRoute, { optional: true });

  readonly activeSection = signal<StoreSettingsSection>("details");
  protected readonly store = signal<Store | null>(null);
  protected readonly fbrSettings = signal<StoreFbrSettings | null>(null);
  protected readonly loading = signal(true);
  protected readonly loadError = signal("");
  protected readonly saving = signal<"profile" | "settings" | null>(null);
  protected readonly togglingFbr = signal<boolean>(false);
  protected readonly profileError = signal("");
  protected readonly settingsError = signal("");

  protected readonly profileForm = new FormGroup({
    name: new FormControl("", {
      nonNullable: true,
      validators: [Validators.maxLength(255)],
    }),
    ntn: new FormControl("", {
      nonNullable: true,
      validators: [taxIdValidator("ntn")],
    }),
    address: new FormControl("", {
      nonNullable: true,
      validators: [Validators.maxLength(1000)],
    }),
    currencyCode: new FormControl("", {
      nonNullable: true,
      validators: [Validators.maxLength(10)],
    }),
    timezone: new FormControl("", {
      nonNullable: true,
      validators: [Validators.maxLength(100)],
    }),
    status: new FormControl<StoreStatus>("ACTIVE", { nonNullable: true }),
  });

  protected readonly settingsForm = new FormGroup({
    invoicePrefix: new FormControl("", {
      nonNullable: true,
      validators: [Validators.maxLength(50)],
    }),
    invoiceNumberStart: new FormControl<number | null>(null, {
      validators: [
        Validators.required,
        Validators.min(0),
        Validators.max(2147483647),
        Validators.pattern(/^\d+$/),
      ],
    }),
    receiptFooter: new FormControl("", {
      nonNullable: true,
      validators: [Validators.maxLength(1000)],
    }),
  });

  private readonly settingsValue = toSignal(
    this.settingsForm.valueChanges.pipe(
      startWith(this.settingsForm.getRawValue()),
    ),
    { initialValue: this.settingsForm.getRawValue() },
  );

  /**
   * The invoice number the next sale will receive, as printed: {prefix}{number}.
   * Reflects unsaved edits; a changed starting number becomes the next number on save.
   */
  protected readonly nextInvoicePreview = computed(() => {
    const value = this.settingsValue();
    const saved = this.store()?.storeSettings;
    const start = value.invoiceNumberStart;
    const startEdited =
      start !== null &&
      start !== undefined &&
      String(start) !== "" &&
      start !== saved?.invoiceNumberStart;
    const number = startEdited ? start : saved?.nextInvoiceNumber;
    if (number === null || number === undefined) return "—";
    return `${value.invoicePrefix ?? ""}${number}`;
  });

  ngOnInit(): void {
    if (this.onboarding()) {
      // Store details were captured in the first setup step; only invoices are configured here.
      this.activeSection.set("invoices");
      void this.load();
      return;
    }
    const sectionParam =
      this.section() ??
      (this.route?.snapshot?.queryParamMap?.get(
        "section",
      ) as StoreSettingsSection | null);
    if (
      sectionParam === "details" ||
      sectionParam === "invoices" ||
      sectionParam === "fbr" ||
      sectionParam === "updates"
    ) {
      this.activeSection.set(sectionParam);
    }
    void this.load();
  }

  setActiveSection(section: StoreSettingsSection): void {
    this.activeSection.set(section);
  }

  protected async checkForUpdates(): Promise<void> {
    await this.updater.checkForUpdates({ silent: false, openDialog: true });
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.loadError.set("");
    try {
      if (this.onboarding()) this.network.requireOnline();
      let store: Store | null = null;
      let lastError: unknown = null;
      if (this.network.online()) {
        try {
          store = await firstValueFrom(this.api.getStore());
        } catch (error) {
          lastError = error;
          if (this.onboarding()) throw error;
        }
      }
      if (!store) {
        const storeId =
          typeof this.auth.user === "function"
            ? this.auth.user()?.storeId
            : null;
        if (storeId) {
          const localStore = await this.storeRepository.findById(storeId);
          if (localStore) {
            const settings = await this.storeRepository.findSettings(storeId);
            store = {
              ...localStore,
              storeSettings: settings ?? undefined,
            };
          }
        }
      }
      if (!store) {
        if (lastError) throw lastError;
        throw new Error("Could not load store settings.");
      }
      this.store.set(store);
      this.resetProfile();
      this.resetSettings();
      if (this.onboarding()) {
        if (!store.storeSettings?.invoicePrefix) {
          this.settingsForm.controls.invoicePrefix.setValue("INV-");
          this.settingsForm.controls.invoicePrefix.markAsDirty();
        }
        if (!store.storeSettings?.receiptFooter) {
          this.settingsForm.controls.receiptFooter.setValue(
            "Thank you for shopping with us!",
          );
          this.settingsForm.controls.receiptFooter.markAsDirty();
        }
      }
      if (!this.onboarding() && this.network.online()) {
        void this.loadFbrSettings();
      }
    } catch (error) {
      this.loadError.set(
        error instanceof Error
          ? error.message
          : "Could not load store settings.",
      );
    } finally {
      this.loading.set(false);
    }
  }

  protected resetProfile(): void {
    const store = this.store();
    if (!store) return;
    this.profileForm.reset({
      name: store.name,
      ntn: store.ntn ?? "",
      address: store.address ?? "",
      currencyCode: store.currencyCode ?? "",
      timezone: store.timezone ?? "",
      status: store.status,
    });
    this.profileError.set("");
  }

  protected resetSettings(): void {
    const settings = this.store()?.storeSettings;
    if (!settings) return;
    this.settingsForm.reset({
      invoicePrefix: settings.invoicePrefix ?? "",
      invoiceNumberStart: settings.invoiceNumberStart,
      receiptFooter: settings.receiptFooter ?? "",
    });
    this.settingsError.set("");
  }

  protected async saveProfile(): Promise<void> {
    this.profileForm.markAllAsTouched();
    const store = this.store();
    if (
      this.profileForm.invalid ||
      !this.profileForm.dirty ||
      this.saving() ||
      !store
    )
      return;
    this.saving.set("profile");
    this.profileError.set("");
    try {
      if (this.onboarding()) this.network.requireOnline();
      if (
        store.status !== "INACTIVE" &&
        this.profileForm.controls.status.value === "INACTIVE"
      ) {
        const confirmed = await this.confirm({
          title: "Deactivate this store?",
          message:
            "You are about to change the store status to inactive. This change is saved directly to the server.",
          confirmLabel: "Deactivate store",
        });
        if (!confirmed) return;
      }
      const controls = this.profileForm.controls;
      const values = this.profileForm.getRawValue();
      const request: UpdateStoreRequest = {
        ...(controls.name.dirty ? { name: values.name } : {}),
        ...(controls.ntn.dirty ? { ntn: normalizeTaxId(values.ntn) } : {}),
        ...(controls.address.dirty ? { address: values.address } : {}),
        ...(controls.currencyCode.dirty
          ? { currencyCode: values.currencyCode }
          : {}),
        ...(controls.timezone.dirty ? { timezone: values.timezone } : {}),
        ...(controls.status.dirty ? { status: values.status } : {}),
      };
      const updated = await firstValueFrom(this.api.updateStore(request));
      this.store.set(updated);
      this.resetProfile();
      // Do not overwrite unsaved invoice/receipt edits with the profile response.
      if (!this.settingsForm.dirty) this.resetSettings();
      this.snackBar.open("Store details saved", "Dismiss", { duration: 3000 });
    } catch (error) {
      this.profileError.set(applyApiError(this.profileForm, error));
    } finally {
      this.saving.set(null);
    }
  }

  protected async saveSettings(): Promise<void> {
    this.settingsForm.markAllAsTouched();
    if (
      this.settingsForm.invalid ||
      !this.settingsForm.dirty ||
      this.saving() ||
      !this.store()
    )
      return;
    this.saving.set("settings");
    this.settingsError.set("");
    try {
      if (this.onboarding()) this.network.requireOnline();
      const controls = this.settingsForm.controls;
      const values = this.settingsForm.getRawValue();
      const request: UpdateStoreSettingsRequest = {
        ...(controls.invoicePrefix.dirty
          ? { invoicePrefix: values.invoicePrefix }
          : {}),
        ...(controls.receiptFooter.dirty
          ? { receiptFooter: values.receiptFooter }
          : {}),
        ...(controls.invoiceNumberStart.dirty &&
        values.invoiceNumberStart !== null
          ? { invoiceNumberStart: values.invoiceNumberStart }
          : {}),
      };
      const settings: StoreSettings = await firstValueFrom(
        this.api.updateSettings(request),
      );
      this.store.update((store) =>
        store ? { ...store, storeSettings: settings } : store,
      );
      this.resetSettings();
      this.snackBar.open("Invoice and receipt settings saved", "Dismiss", {
        duration: 3000,
      });
    } catch (error) {
      this.settingsError.set(applyApiError(this.settingsForm, error));
    } finally {
      this.saving.set(null);
    }
  }

  async canLeave(): Promise<boolean> {
    if (!this.auth.isAuthenticated()) return true;
    if (this.saving()) return false;
    if (!this.profileForm.dirty && !this.settingsForm.dirty) return true;
    return this.confirm({
      title: "Discard unsaved changes?",
      message:
        "Your changes have not been saved to the server. Leave this page and discard them?",
      confirmLabel: "Discard changes",
    });
  }

  protected async continueSetup(): Promise<void> {
    if (this.saving() || this.loading() || !this.store()) return;
    if (!this.network.online()) {
      this.settingsError.set("Reconnect to continue store setup.");
      return;
    }
    if (this.profileForm.dirty) await this.saveProfile();
    if (this.profileForm.dirty || this.profileError()) return;
    if (this.settingsForm.dirty) await this.saveSettings();
    if (!this.settingsForm.dirty && !this.settingsError())
      this.completed.emit();
  }

  protected async toggleFbrReporting(): Promise<void> {
    const current = this.fbrSettings();
    if (!current) return;
    this.togglingFbr.set(true);
    try {
      const nextState = !current.reportingEnabled;
      const updated = await firstValueFrom(
        this.fbrApi.updateSettings({
          reportingEnabled: nextState,
          expectedVersion: current.configVersion,
        }),
      );
      this.fbrSettings.set(updated);
      this.snackBar.open(
        nextState
          ? "FBR live reporting resumed."
          : "FBR live reporting paused. Sales continue normally.",
        "OK",
        { duration: 4000 },
      );
    } catch (err: unknown) {
      this.snackBar.open(
        err instanceof Error
          ? err.message
          : "Failed to update FBR reporting status",
        "Dismiss",
        { duration: 5000 },
      );
    } finally {
      this.togglingFbr.set(false);
    }
  }

  private async loadFbrSettings(): Promise<void> {
    try {
      const fbr = await firstValueFrom(this.fbrApi.getSettings());
      this.fbrSettings.set(fbr);
    } catch {
      // Ignored: store settings functions even without FBR status
    }
  }

  @HostListener("window:beforeunload", ["$event"])
  protected beforeUnload(event: BeforeUnloadEvent): void {
    if (this.saving() || this.profileForm.dirty || this.settingsForm.dirty)
      event.preventDefault();
  }

  private async confirm(data: StoreConfirmDialogData): Promise<boolean> {
    return (
      (await firstValueFrom(
        this.dialog
          .open<StoreConfirmDialogComponent, StoreConfirmDialogData, boolean>(
            StoreConfirmDialogComponent,
            { data, width: "440px" },
          )
          .afterClosed(),
      )) === true
    );
  }
}
