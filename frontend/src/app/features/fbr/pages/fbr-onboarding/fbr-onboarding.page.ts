import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  computed,
  inject,
  signal,
} from "@angular/core";
import { FormBuilder, ReactiveFormsModule, Validators } from "@angular/forms";
import { MatButtonModule } from "@angular/material/button";
import { MatCheckboxModule } from "@angular/material/checkbox";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatProgressBarModule } from "@angular/material/progress-bar";
import { MatSelectModule } from "@angular/material/select";
import { MatSnackBar } from "@angular/material/snack-bar";
import { ActivatedRoute, Router, RouterLink } from "@angular/router";
import { firstValueFrom } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { OnlineService } from "../../../../core/network/online.service";
import { FormAlertComponent } from "../../../../shared/components/form-alert/form-alert.component";
import { FormFieldComponent } from "../../../../shared/components/form-field/form-field.component";
import { Store } from "../../../store/store.model";
import { StoreApiService } from "../../../store/store-api.service";
import {
  FbrReadiness,
  StoreFbrSettings,
  UpdateStoreFbrSettingsRequest,
} from "../../models/fbr-settings.model";
import { FbrSettingsApiService } from "../../services/fbr-settings-api.service";
import { normalizeTaxId, taxIdValidator } from "../../../../shared/tax/tax-ids";

export interface WizardStepInfo {
  readonly number: number;
  readonly title: string;
  readonly summary: string;
}

export interface FiscalSaleTypeOption {
  readonly id: string;
  readonly label: string;
  readonly description: string;
  readonly example: string;
}

export const WIZARD_STEPS: readonly WizardStepInfo[] = [
  { number: 1, title: "Overview", summary: "Scope & applicability" },
  { number: 2, title: "Store identity", summary: "Legal & tax registration" },
  { number: 3, title: "Business profile", summary: "Activity & sector" },
  { number: 4, title: "Catalog mapping", summary: "HS/PCT & tax categories" },
  { number: 5, title: "Buyer capture", summary: "Walk-in vs B2B" },
  {
    number: 6,
    title: "Readiness checks",
    summary: "Vault credentials & sandbox",
  },
  { number: 7, title: "Activation", summary: "Acknowledge & enable reporting" },
];

@Component({
  selector: "app-fbr-onboarding-page",
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatCheckboxModule,
    FormAlertComponent,
    FormFieldComponent,
  ],
  templateUrl: "./fbr-onboarding.page.html",
  host: { class: "block max-w-[1040px] mx-auto py-6 px-4" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FbrOnboardingPage implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly fbrApi = inject(FbrSettingsApiService);
  private readonly storeApi = inject(StoreApiService);
  private readonly auth = inject(AuthService);
  private readonly snackBar = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly network = inject(OnlineService);

  readonly steps = WIZARD_STEPS;
  readonly currentStep = signal<number>(1);
  readonly loading = signal<boolean>(true);
  readonly saving = signal<boolean>(false);
  readonly error = signal<string>("");

  readonly store = signal<Store | null>(null);
  readonly fbrSettings = signal<StoreFbrSettings | null>(null);
  readonly readiness = signal<FbrReadiness | null>(null);

  readonly isOwner = computed(() => this.auth.user()?.role === "OWNER");
  readonly isActivated = computed(
    () => this.fbrSettings()?.onboardingStatus === "ACTIVATED",
  );
  readonly isReportingActive = computed(
    () => this.isActivated() && !!this.fbrSettings()?.reportingEnabled,
  );

  // Edit mode toggle for post-activation management
  readonly isEditing = signal<boolean>(false);
  readonly togglingReporting = signal<boolean>(false);

  // Step 6 Custom Vault Credential Form State
  readonly savingCredential = signal<boolean>(false);
  readonly credentialError = signal<string>("");
  readonly credentialSuccess = signal<string>("");

  // Forms for wizard steps
  readonly legalForm = this.fb.nonNullable.group({
    name: ["", [Validators.required, Validators.maxLength(255)]],
    ntn: ["", [Validators.required, taxIdValidator("ntn")]],
    address: ["", [Validators.required, Validators.maxLength(1000)]],
    sellerProvinceCode: ["PB", [Validators.required]],
    salesTaxRegistrationStatus: ["REGISTERED", [Validators.required]],
    strn: ["", [Validators.required, taxIdValidator("strn")]],
  });

  readonly profileForm = this.fb.nonNullable.group({
    businessActivity: ["RETAIL", [Validators.required]],
    sector: ["FAST_MOVING_CONSUMER_GOODS", [Validators.required]],
    defaultSaleTypeId: ["Goods at standard rate", [Validators.required]],
  });

  readonly credentialForm = this.fb.nonNullable.group({
    bearerToken: ["", [Validators.required, Validators.minLength(8)]],
    environment: ["SANDBOX", [Validators.required]],
  });

  readonly activationForm = this.fb.nonNullable.group({
    acknowledgeOfflineContinuity: [false, [Validators.requiredTrue]],
    acknowledgeNoAutoRetry: [false, [Validators.requiredTrue]],
    acknowledgeProvisionalReceipts: [false, [Validators.requiredTrue]],
    enableReporting: [false],
  });

  readonly provinces = [
    { code: "PB", name: "Punjab" },
    { code: "SD", name: "Sindh" },
    { code: "KP", name: "Khyber Pakhtunkhwa" },
    { code: "BA", name: "Balochistan" },
    { code: "ICT", name: "Islamabad Capital Territory" },
  ];

  readonly businessActivities = [
    { id: "RETAIL", label: "Tier-1 Retail (Standard Retail POS)" },
  ];

  readonly sectors = [
    {
      id: "FAST_MOVING_CONSUMER_GOODS",
      label: "Fast Moving Consumer Goods (FMCG)",
    },
    { id: "GENERAL_WHOLESALE", label: "General Merchandise & Retail" },
    { id: "PHARMACEUTICALS", label: "Pharmaceuticals & Healthcare" },
    { id: "TEXTILES", label: "Textiles & Garments" },
    { id: "ELECTRONICS", label: "Consumer Electronics & Appliances" },
  ];

  readonly fiscalSaleTypes: readonly FiscalSaleTypeOption[] = [
    {
      id: "Goods at standard rate",
      label: "Goods at standard rate (18% Standard Sales Tax)",
      description:
        "Default 18% sales tax applied to general commercial goods under Section 3 of Sales Tax Act 1990.",
      example:
        "General retail merchandise, apparel, hardware, electronics, personal care products.",
    },
    {
      id: "Third Schedule Goods",
      label: "Third Schedule Goods (Printed MRP Retail Items)",
      description:
        "Packaged consumer items where sales tax is assessed on the manufacturer's printed Maximum Retail Price (MRP).",
      example:
        "Packaged beverages, juices, tea, biscuits, confectionery, detergents, soaps, branded consumer packaged goods.",
    },
    {
      id: "Reduced Rate Goods",
      label: "Reduced Rate Goods (8th Schedule Items)",
      description:
        "Essential or notified consumer items taxable at concessionary lower rates under the Eighth Schedule.",
      example:
        "Specified subsidized edible oils, locally produced dairy products, notified agricultural supplies.",
    },
    {
      id: "Exempt Goods",
      label: "Exempt Goods (6th Schedule Items)",
      description:
        "Non-taxable goods completely exempt from sales tax under the Sixth Schedule (0% tax).",
      example:
        "Unprocessed fresh fruits, vegetables, fresh meat, pulses, educational books, basic medicines.",
    },
    {
      id: "Zero Rated Goods",
      label: "Zero Rated Goods (5th Schedule Items)",
      description:
        "0% rate supplies under the Fifth Schedule eligible for input tax refund/adjustment.",
      example:
        "Direct export merchandise, notified supplies to export processing zones, certified diplomatic supplies.",
    },
    {
      id: "Services at standard rate",
      label: "Services at standard rate (Provincial Sales Tax)",
      description:
        "Services subject to provincial revenue authorities (PRA, SRB, KPRA, BRA) at standard provincial rates.",
      example:
        "In-store tailoring, repairs, installation, delivery charges, customer support fees.",
    },
  ];

  getSelectedSaleType(): FiscalSaleTypeOption | undefined {
    const currentId = this.profileForm.controls.defaultSaleTypeId.value;
    return this.fiscalSaleTypes.find((t) => t.id === currentId);
  }

  async ngOnInit(): Promise<void> {
    const editParam = this.route.snapshot.queryParamMap.get("edit");
    if (editParam === "true") {
      this.isEditing.set(true);
    }
    await this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    this.error.set("");
    try {
      const [currentStore, settings, readinessStatus] = await Promise.all([
        firstValueFrom(this.storeApi.getStore()),
        firstValueFrom(this.fbrApi.getSettings()),
        firstValueFrom(this.fbrApi.getReadiness()),
      ]);

      this.store.set(currentStore);
      this.fbrSettings.set(settings);
      this.readiness.set(readinessStatus);

      // Populate legal details form
      this.legalForm.patchValue({
        name: currentStore.name || "",
        ntn: currentStore.ntn || "",
        address: currentStore.address || "",
        sellerProvinceCode:
          currentStore.sellerProvinceCode || settings.sellerProvinceCode || "PB",
        salesTaxRegistrationStatus: "REGISTERED",
        strn: currentStore.strn || "",
      });

      // Populate profile form (locked to RETAIL, statutory sale type)
      this.profileForm.patchValue({
        businessActivity: "RETAIL",
        sector: settings.sector || "FAST_MOVING_CONSUMER_GOODS",
        defaultSaleTypeId:
          settings.defaultSaleTypeId || "Goods at standard rate",
      });

      // Populate credential form default env
      this.credentialForm.patchValue({
        environment: settings.environment || "SANDBOX",
      });

      // Populate activation form
      this.activationForm.patchValue({
        enableReporting: settings.reportingEnabled,
        acknowledgeOfflineContinuity: settings.onboardingStatus === "ACTIVATED",
        acknowledgeNoAutoRetry: settings.onboardingStatus === "ACTIVATED",
        acknowledgeProvisionalReceipts:
          settings.onboardingStatus === "ACTIVATED",
      });

      // Resumable: Restore step from persisted settings (1..7)
      if (settings.onboardingStep >= 1 && settings.onboardingStep <= 7) {
        this.currentStep.set(settings.onboardingStep);
      }
    } catch (err: unknown) {
      this.error.set(
        err instanceof Error
          ? err.message
          : "Failed to load FBR onboarding state",
      );
    } finally {
      this.loading.set(false);
    }
  }

  async saveAndContinue(): Promise<void> {
    const step = this.currentStep();
    this.saving.set(true);
    this.error.set("");

    try {
      if (step === 2) {
        // Step 2: Save Legal Store Details to both Store profile and FBR settings
        if (this.legalForm.invalid) {
          this.legalForm.markAllAsTouched();
          this.saving.set(false);
          return;
        }

        const legalVal = this.legalForm.getRawValue();
        const currentStore = this.store();
        if (currentStore) {
          const updatedStore = await firstValueFrom(
            this.storeApi.updateStore({
              name: legalVal.name,
              ntn: normalizeTaxId(legalVal.ntn),
              address: legalVal.address,
              salesTaxRegistrationStatus: "REGISTERED",
              strn: normalizeTaxId(legalVal.strn),
              sellerProvinceCode: legalVal.sellerProvinceCode,
              ...(currentStore.currencyCode
                ? { currencyCode: currentStore.currencyCode }
                : {}),
              ...(currentStore.timezone
                ? { timezone: currentStore.timezone }
                : {}),
              status: currentStore.status,
            }),
          );
          this.store.set(updatedStore);
        }

        await this.persistFbrStep({
          sellerProvinceCode: legalVal.sellerProvinceCode,
          registrationStatus: "REGISTERED",
          onboardingStep: 3,
          onboardingStatus: "IN_PROGRESS",
        });

        this.currentStep.set(3);
      } else if (step === 3) {
        // Step 3: Save Business Profile
        if (this.profileForm.invalid) {
          this.profileForm.markAllAsTouched();
          this.saving.set(false);
          return;
        }

        const profileVal = this.profileForm.getRawValue();
        await this.persistFbrStep({
          businessActivity: profileVal.businessActivity,
          sector: profileVal.sector,
          defaultSaleTypeId: profileVal.defaultSaleTypeId,
          onboardingStep: 4,
          onboardingStatus: "IN_PROGRESS",
        });

        this.currentStep.set(4);
      } else if (step === 4) {
        // Step 4: Advance to Buyer Capture
        await this.persistFbrStep({
          onboardingStep: 5,
          onboardingStatus: "IN_PROGRESS",
        });
        this.currentStep.set(5);
      } else if (step === 5) {
        // Step 5: Advance to Sandbox Verification & refresh live readiness
        await this.persistFbrStep({
          onboardingStep: 6,
          onboardingStatus: "IN_PROGRESS",
        });
        const updatedReadiness = await firstValueFrom(
          this.fbrApi.getReadiness(),
        );
        this.readiness.set(updatedReadiness);
        this.currentStep.set(6);
      } else if (step === 6) {
        // Step 6: Advance to Production Review & Activation
        await this.persistFbrStep({
          onboardingStep: 7,
          onboardingStatus: "COMPLETED",
        });
        this.currentStep.set(7);
      } else if (step === 7) {
        // Step 7: Complete Activation!
        if (this.activationForm.invalid) {
          this.activationForm.markAllAsTouched();
          this.saving.set(false);
          return;
        }

        const actVal = this.activationForm.getRawValue();
        await this.persistFbrStep({
          reportingEnabled: actVal.enableReporting,
          onboardingStatus: "ACTIVATED",
          onboardingStep: 7,
        });

        this.snackBar.open(
          "FBR Digital Invoicing integration successfully configured and activated!",
          "OK",
          {
            duration: 5000,
          },
        );
        this.isEditing.set(false);
        this.router.navigate(["/sales"]);
      } else {
        // Step 1: Advance to Step 2
        await this.persistFbrStep({
          onboardingStep: 2,
          onboardingStatus: "IN_PROGRESS",
        });
        this.currentStep.set(2);
      }
    } catch (err: unknown) {
      this.error.set(
        err instanceof Error
          ? err.message
          : "Failed to persist onboarding progress",
      );
    } finally {
      this.saving.set(false);
    }
  }

  async bindCustomCredential(): Promise<void> {
    if (this.credentialForm.invalid) {
      this.credentialForm.markAllAsTouched();
      return;
    }

    this.savingCredential.set(true);
    this.credentialError.set("");
    this.credentialSuccess.set("");

    try {
      const val = this.credentialForm.getRawValue();
      await firstValueFrom(
        this.fbrApi.bindCredential({
          bearerToken: val.bearerToken,
          environment: val.environment,
        }),
      );

      this.credentialSuccess.set(
        "FBR cryptographic credential successfully bound and encrypted in backend vault!",
      );
      this.snackBar.open(
        "FBR cryptographic credential provisioned in vault!",
        "OK",
        { duration: 4000 },
      );
      this.credentialForm.controls.bearerToken.reset();

      // Refresh live readiness
      const [updatedReadiness, updatedSettings] = await Promise.all([
        firstValueFrom(this.fbrApi.getReadiness()),
        firstValueFrom(this.fbrApi.getSettings()),
      ]);
      this.readiness.set(updatedReadiness);
      this.fbrSettings.set(updatedSettings);
    } catch (err: unknown) {
      this.credentialError.set(
        err instanceof Error
          ? err.message
          : "Failed to provision credential in backend vault",
      );
    } finally {
      this.savingCredential.set(false);
    }
  }

  async toggleReporting(): Promise<void> {
    const current = this.fbrSettings();
    if (!current) return;

    this.togglingReporting.set(true);
    this.error.set("");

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
          : "FBR live reporting paused. Local sales continue safely.",
        "OK",
        { duration: 4000 },
      );
    } catch (err: unknown) {
      this.error.set(
        err instanceof Error
          ? err.message
          : "Failed to update FBR reporting state",
      );
    } finally {
      this.togglingReporting.set(false);
    }
  }

  startEditing(step: number = 2): void {
    this.isEditing.set(true);
    this.goToStep(step);
  }

  exitEditing(): void {
    this.isEditing.set(false);
  }

  goToStep(targetStep: number): void {
    if (targetStep < 1 || targetStep > 7) return;
    this.currentStep.set(targetStep);
  }

  private async persistFbrStep(
    updates: UpdateStoreFbrSettingsRequest,
  ): Promise<void> {
    const current = this.fbrSettings();
    const payload: UpdateStoreFbrSettingsRequest = {
      ...updates,
      expectedVersion: current?.configVersion,
    };
    const saved = await firstValueFrom(this.fbrApi.updateSettings(payload));
    this.fbrSettings.set(saved);
  }
}
