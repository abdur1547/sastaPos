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
import { Router, RouterLink } from "@angular/router";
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

export interface WizardStepInfo {
  readonly number: number;
  readonly title: string;
  readonly summary: string;
}

export const WIZARD_STEPS: readonly WizardStepInfo[] = [
  { number: 1, title: "Overview", summary: "Scope & applicability" },
  { number: 2, title: "Store identity", summary: "Legal & tax registration" },
  { number: 3, title: "Business profile", summary: "Activity & sector" },
  { number: 4, title: "Catalog mapping", summary: "HS/PCT & tax categories" },
  { number: 5, title: "Buyer capture", summary: "Filer vs unregistered" },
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
    () =>
      this.fbrSettings()?.onboardingStatus === "ACTIVATED" &&
      this.fbrSettings()?.reportingEnabled,
  );

  // Forms for wizard steps
  readonly legalForm = this.fb.nonNullable.group({
    name: ["", [Validators.required, Validators.maxLength(255)]],
    ntn: ["", [Validators.required, Validators.maxLength(50)]],
    address: ["", [Validators.required, Validators.maxLength(1000)]],
    sellerProvinceCode: ["PB", [Validators.required]],
    salesTaxRegistrationStatus: ["UNREGISTERED", [Validators.required]],
    strn: ["", [Validators.maxLength(50)]],
  });

  readonly profileForm = this.fb.nonNullable.group({
    businessActivity: ["WHOLESALE", [Validators.required]],
    sector: ["FAST_MOVING_CONSUMER_GOODS", [Validators.required]],
    defaultSaleTypeId: ["Standard Rate", [Validators.required]],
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
    { id: "WHOLESALE", label: "Wholesale Distribution" },
    { id: "RETAIL", label: "Tier-1 Retail" },
    { id: "MANUFACTURING", label: "Manufacturing & Processing" },
    { id: "SERVICES", label: "Commercial Services" },
  ];

  readonly sectors = [
    {
      id: "FAST_MOVING_CONSUMER_GOODS",
      label: "Fast Moving Consumer Goods (FMCG)",
    },
    { id: "GENERAL_WHOLESALE", label: "General Merchandise & Wholesale" },
    { id: "PHARMACEUTICALS", label: "Pharmaceuticals & Healthcare" },
    { id: "TEXTILES", label: "Textiles & Garments" },
    { id: "ELECTRONICS", label: "Consumer Electronics & Appliances" },
  ];

  async ngOnInit(): Promise<void> {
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
        sellerProvinceCode: settings.sellerProvinceCode || "PB",
        salesTaxRegistrationStatus:
          settings.registrationStatus || "UNREGISTERED",
        strn: "",
      });

      // Populate profile form
      this.profileForm.patchValue({
        businessActivity: settings.businessActivity || "WHOLESALE",
        sector: settings.sector || "FAST_MOVING_CONSUMER_GOODS",
        defaultSaleTypeId: settings.defaultSaleTypeId || "Standard Rate",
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
          await firstValueFrom(
            this.storeApi.updateStore({
              name: legalVal.name,
              ntn: legalVal.ntn,
              address: legalVal.address,
              ...(currentStore.currencyCode
                ? { currencyCode: currentStore.currencyCode }
                : {}),
              ...(currentStore.timezone
                ? { timezone: currentStore.timezone }
                : {}),
              status: currentStore.status,
            }),
          );
        }

        await this.persistFbrStep({
          sellerProvinceCode: legalVal.sellerProvinceCode,
          registrationStatus: legalVal.salesTaxRegistrationStatus,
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
