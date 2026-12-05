import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  ErrorHandler,
  OnDestroy,
  OnInit,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild,
} from "@angular/core";
import { takeUntilDestroyed } from "@angular/core/rxjs-interop";
import {
  AbstractControl,
  FormBuilder,
  FormGroupDirective,
  FormControl,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from "@angular/forms";
import { MatButtonModule } from "@angular/material/button";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatProgressSpinnerModule } from "@angular/material/progress-spinner";
import { MatSelectModule } from "@angular/material/select";
import { MatSlideToggleModule } from "@angular/material/slide-toggle";

import { environment } from "../../../../../environments/environment";
import {
  ScanConsumer,
  ScanConsumerService,
} from "../../../../core/hardware/scan-consumer.service";
import {
  ScannerGateway,
  ScannerSimulation,
} from "../../../../core/hardware/scanner.gateway";
import { FormAlertComponent } from "../../../../shared/components/form-alert/form-alert.component";
import { SearchSelectComponent } from "../../../../shared/components/search-select/search-select.component";
import { SearchSelectOption } from "../../../../shared/components/search-select/search-select.model";
import { SRO_SCHEDULES } from "../../../../shared/tax/sro-schedules";
import {
  DEFAULT_TAX_TREATMENT,
  STANDARD_SALES_TAX_RATE,
  TAX_TREATMENT_OPTIONS,
  TaxTreatment,
  needsSro,
} from "../../../../shared/tax/tax-treatment";
import { Product } from "../../product.model";
import {
  UnitOfMeasureOption,
  toUnitSelectOptions,
} from "../../product-lookup.model";
import { ProductFormValue } from "./product-form.model";

const MAX_TEXT = 255;
const DECIMAL_PATTERN = /^\d{1,16}(\.\d{1,2})?$/;
const RATE_PATTERN = /^\d{1,3}(\.\d{1,4})?$/;

/** A reduced rate must be above 0% and below the standard rate. */
function reducedRateValidator(control: AbstractControl): ValidationErrors | null {
  const value = String(control.value ?? "").trim();
  if (!value || !RATE_PATTERN.test(value)) {
    return null;
  }
  const rate = Number(value);
  return rate > 0 && rate < Number(STANDARD_SALES_TAX_RATE)
    ? null
    : { rateRange: true };
}

const SRO_OPTIONS: readonly SearchSelectOption[] = SRO_SCHEDULES.map(
  (schedule) => ({
    value: schedule.description,
    label: `${schedule.description} (${schedule.code})`,
  }),
);

/** One form for both creating and editing a product; pass `product` to edit. */
@Component({
  selector: "app-product-form",
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressSpinnerModule,
    MatSlideToggleModule,
    FormAlertComponent,
    MatSelectModule,
    SearchSelectComponent,
  ],
  templateUrl: "./product-form.component.html",
  host: { class: "block" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductFormComponent implements OnInit, OnDestroy {
  readonly product = input<Product | null>(null);
  readonly unitsOfMeasure = input<readonly UnitOfMeasureOption[]>([]);
  /** Hides the tax treatment section (new products are then standard-rated). */
  readonly showTaxes = input(true);
  readonly saving = input(false);
  readonly errorMessage = input("");

  readonly submitted = output<ProductFormValue>();
  private readonly formDirective = viewChild(FormGroupDirective);
  readonly cancelled = output<void>();

  protected readonly isEdit = computed(() => this.product() !== null);
  protected readonly unitOptions = computed(() =>
    toUnitSelectOptions(this.unitsOfMeasure()),
  );
  protected readonly taxTreatments = TAX_TREATMENT_OPTIONS;
  protected readonly sroOptions = SRO_OPTIONS;
  protected readonly development = !environment.production;
  protected readonly simulatedBarcode = new FormControl("036000291452", {
    nonNullable: true,
  });
  protected readonly scannerReady = signal(false);
  protected readonly scannerBusy = signal(false);
  protected readonly scannerError = signal("");

  private readonly scanner = inject(ScannerGateway);
  private readonly consumers = inject(ScanConsumerService);
  private readonly errorHandler = inject(ErrorHandler);
  private readonly barcodeInput =
    viewChild<ElementRef<HTMLInputElement>>("barcodeInput");
  private readonly barcodeFocused = signal(false);
  private simulation: ScannerSimulation | null = null;
  private consumer: ScanConsumer | null = null;
  private destroyed = false;

  private readonly formBuilder = inject(FormBuilder).nonNullable;
  protected readonly form = this.formBuilder.group({
    name: ["", [Validators.required, Validators.maxLength(MAX_TEXT)]],
    sku: ["", Validators.maxLength(MAX_TEXT)],
    barcode: ["", Validators.maxLength(MAX_TEXT)],
    pctCode: ["", [Validators.required, Validators.maxLength(MAX_TEXT)]],
    description: ["", Validators.maxLength(5000)],
    unitPrice: ["", [Validators.required, Validators.pattern(DECIMAL_PATTERN)]],
    stockQuantity: [
      "0",
      [Validators.required, Validators.pattern(DECIMAL_PATTERN)],
    ],
    unitsOfMeasureId: ["", Validators.required],
    taxClassification: [DEFAULT_TAX_TREATMENT as TaxTreatment],
    retailPrice: ["", Validators.pattern(DECIMAL_PATTERN)],
    salesTaxRate: ["", [Validators.pattern(RATE_PATTERN), reducedRateValidator]],
    sroScheduleNo: ["", Validators.maxLength(100)],
    sroItemSerialNo: ["", Validators.maxLength(100)],
    status: [true],
  });

  /** The chosen treatment, so the template shows only the fields it needs. */
  protected readonly treatment = signal<TaxTreatment>(DEFAULT_TAX_TREATMENT);
  protected readonly treatmentHint = computed(
    () =>
      TAX_TREATMENT_OPTIONS.find((option) => option.value === this.treatment())
        ?.hint ?? "",
  );
  protected readonly showRetailPrice = computed(
    () => this.treatment() === "THIRD_SCHEDULE",
  );
  protected readonly showReducedRate = computed(
    () => this.treatment() === "REDUCED_RATED",
  );
  protected readonly showSro = computed(() => needsSro(this.treatment()));

  constructor() {
    this.form.controls.taxClassification.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe((treatment) => this.applyTreatment(treatment));
    effect(() => {
      if (this.barcodeFocused() && !this.saving()) {
        this.activateBarcodeConsumer();
      } else {
        this.releaseBarcodeConsumer();
      }
    });
    effect(() => {
      const product = this.product();
      if (!product) {
        return;
      }
      this.form.reset({
        name: product.name,
        sku: product.sku ?? "",
        barcode: product.barcode ?? "",
        pctCode: product.pctCode,
        description: product.description ?? "",
        unitPrice: product.unitPrice,
        stockQuantity: product.stockQuantity,
        unitsOfMeasureId: product.unitsOfMeasureId,
        taxClassification: product.taxClassification,
        retailPrice: product.retailPrice ?? "",
        salesTaxRate: product.salesTaxRate
          ? trimRate(product.salesTaxRate)
          : "",
        sroScheduleNo: product.sroScheduleNo ?? "",
        sroItemSerialNo: product.sroItemSerialNo ?? "",
        status: product.status === "ACTIVE",
      });
      this.applyTreatment(product.taxClassification);
      // Stock is changed through stock movements, never through the product form.
      this.form.controls.stockQuantity.disable();
    });
  }

  async ngOnInit(): Promise<void> {
    if (!this.development) {
      return;
    }
    try {
      const simulation = await this.scanner.openSimulator((event) => {
        if (
          !this.destroyed &&
          !this.saving() &&
          this.barcodeFocused() &&
          this.form.controls.barcode.enabled
        ) {
          this.consumer?.receive(event);
        }
      });
      if (this.destroyed) {
        await simulation.close();
        return;
      }
      this.simulation = simulation;
      this.scannerReady.set(true);
    } catch (error) {
      this.reportScannerError(error);
    }
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    this.releaseBarcodeConsumer();
    if (this.simulation) {
      void this.simulation
        .close()
        .catch((error: unknown) => this.errorHandler.handleError(error));
      this.simulation = null;
    }
  }

  protected focusBarcode(): void {
    this.barcodeFocused.set(true);
    this.activateBarcodeConsumer();
  }

  protected blurBarcode(): void {
    this.barcodeFocused.set(false);
    this.releaseBarcodeConsumer();
  }

  protected async simulateScan(): Promise<void> {
    if (
      !this.simulation ||
      !this.scannerReady() ||
      this.scannerBusy() ||
      this.saving() ||
      this.form.controls.barcode.disabled
    ) {
      return;
    }
    this.barcodeInput()?.nativeElement.focus();
    this.scannerBusy.set(true);
    this.scannerError.set("");
    try {
      await this.simulation.sendChunk(`${this.simulatedBarcode.value}\r`);
    } catch (error) {
      this.reportScannerError(error);
    } finally {
      this.scannerBusy.set(false);
    }
  }

  private activateBarcodeConsumer(): void {
    if (
      this.consumer ||
      this.destroyed ||
      this.saving() ||
      this.form.controls.barcode.disabled
    ) {
      return;
    }
    this.consumer = this.consumers.activate(
      (barcode) => {
        this.form.controls.barcode.setValue(barcode);
        this.form.controls.barcode.markAsDirty();
        this.scannerError.set("");
      },
      (message) => this.scannerError.set(message),
    );
  }

  private releaseBarcodeConsumer(): void {
    this.consumer?.release();
    this.consumer = null;
  }

  private reportScannerError(error: unknown): void {
    if (this.destroyed) {
      this.errorHandler.handleError(error);
      return;
    }
    this.scannerError.set(
      error instanceof Error ? error.message : String(error),
    );
  }

  protected submit(): void {
    if (this.saving()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.blurBarcode();
    const value = this.form.getRawValue();
    this.submitted.emit({
      ...value,
      status: value.status ? "ACTIVE" : "INACTIVE",
    });
  }

  protected fieldError(control: AbstractControl): string {
    const errors = control.errors;
    if (!errors) {
      return "";
    }

    if (errors["required"]) {
      return "This field is required.";
    }
    if (errors["positive"]) {
      return "Enter an amount greater than 0.";
    }
    if (errors["rateRange"]) {
      return `Enter a rate above 0% and below ${Number(STANDARD_SALES_TAX_RATE)}%.`;
    }
    if (errors["pattern"] && control === this.form.controls.salesTaxRate) {
      return "Enter a percentage, e.g. 10 or 17.5.";
    }
    if (errors["maxlength"]) {
      return `Must be at most ${errors["maxlength"].requiredLength} characters.`;
    }
    if (errors["pattern"]) {
      return "Enter a non-negative amount with up to 2 decimals.";
    }
    return "This value is invalid.";
  }

  /**
   * Shows and requires only the fields the treatment uses: printed retail price for 3rd Schedule,
   * rate for reduced-rate, SRO schedule and item for reduced, zero-rated and exempt goods.
   */
  private applyTreatment(treatment: TaxTreatment): void {
    this.treatment.set(treatment);
    const controls = this.form.controls;
    setRequired(controls.retailPrice, treatment === "THIRD_SCHEDULE", [
      Validators.pattern(DECIMAL_PATTERN),
      positiveValidator,
    ]);
    setRequired(controls.salesTaxRate, treatment === "REDUCED_RATED", [
      Validators.pattern(RATE_PATTERN),
      reducedRateValidator,
    ]);
    setRequired(controls.sroScheduleNo, needsSro(treatment), [
      Validators.maxLength(100),
    ]);
    setRequired(controls.sroItemSerialNo, needsSro(treatment), [
      Validators.maxLength(100),
    ]);
  }

  reset(): void {
    // resetForm() also clears the directive's submitted flag so errors don't reappear.
    const directive = this.formDirective();
    if (directive) {
      directive.resetForm();
    } else {
      this.form.reset();
    }
    this.applyTreatment(this.form.controls.taxClassification.value);
  }

  hasDraft(): boolean {
    return this.form.dirty;
  }
}

function positiveValidator(control: AbstractControl): ValidationErrors | null {
  const value = String(control.value ?? "").trim();
  return value && DECIMAL_PATTERN.test(value) && Number(value) <= 0
    ? { positive: true }
    : null;
}

function setRequired(
  control: AbstractControl,
  required: boolean,
  validators: ((control: AbstractControl) => ValidationErrors | null)[],
): void {
  control.setValidators(
    required ? [Validators.required, ...validators] : validators,
  );
  control.updateValueAndValidity({ emitEvent: false });
}

/** "10.0000" -> "10", "17.5000" -> "17.5" for display in the rate field. */
function trimRate(rate: string): string {
  return rate.includes(".") ? rate.replace(/\.?0+$/, "") : rate;
}
