import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
} from "@angular/core";
import { takeUntilDestroyed, toSignal } from "@angular/core/rxjs-interop";
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from "@angular/forms";
import { MatButtonModule } from "@angular/material/button";
import { MatButtonToggleModule } from "@angular/material/button-toggle";
import {
  MAT_DIALOG_DATA,
  MatDialogModule,
  MatDialogRef,
} from "@angular/material/dialog";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatSelectModule } from "@angular/material/select";

import { SearchSelectComponent } from "../../../../shared/components/search-select/search-select.component";
import { SearchSelectOption } from "../../../../shared/components/search-select/search-select.model";

import {
  NewStockAdjustment,
  ProductOption,
  StockMovementReason,
} from "../../models/inventory.model";

type AdjustmentType = "ADJUSTMENT_IN" | "ADJUSTMENT_OUT";

interface ReasonOption {
  readonly value: StockMovementReason;
  readonly label: string;
}

const REASONS: Record<AdjustmentType, readonly ReasonOption[]> = {
  ADJUSTMENT_IN: [
    { value: "RESTOCK", label: "Restock (goods received)" },
    { value: "OPENING_STOCK", label: "Opening stock" },
    { value: "STOCKTAKE", label: "Stocktake correction" },
    { value: "OTHER", label: "Other" },
  ],
  ADJUSTMENT_OUT: [
    { value: "STOCKTAKE", label: "Stocktake correction" },
    { value: "DAMAGE", label: "Damaged goods" },
    { value: "LOSS", label: "Loss / shrinkage" },
    { value: "OTHER", label: "Other" },
  ],
};

const NOTE_PLACEHOLDERS: Partial<Record<StockMovementReason, string>> = {
  RESTOCK: "e.g. Delivery from supplier, bill #1234",
  OPENING_STOCK: "e.g. Stock on hand when we started using the POS",
  STOCKTAKE: "e.g. Monthly shelf count",
  DAMAGE: "e.g. Broken in storage",
  LOSS: "e.g. Missing after count",
};

export interface AdjustmentDialogData {
  readonly products: readonly ProductOption[];
  readonly preselectedProductId?: string;
}

@Component({
  selector: "app-inventory-adjustment-dialog",
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    SearchSelectComponent,
  ],
  templateUrl: "./inventory-adjustment-dialog.component.html",
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryAdjustmentDialogComponent {
  private readonly dialogRef = inject(
    MatDialogRef<InventoryAdjustmentDialogComponent>,
  );
  protected readonly data = inject<AdjustmentDialogData>(MAT_DIALOG_DATA);

  protected readonly errorMessage = signal("");

  protected readonly form = new FormGroup({
    productId: new FormControl(this.data.preselectedProductId ?? "", {
      nonNullable: true,
      validators: [Validators.required],
    }),
    type: new FormControl<AdjustmentType>("ADJUSTMENT_IN", {
      nonNullable: true,
    }),
    quantity: new FormControl("", [
      Validators.required,
      Validators.pattern(/^\d+(\.\d{1,2})?$/),
    ]),
    unitCost: new FormControl("", [Validators.pattern(/^\d+(\.\d{1,6})?$/)]),
    reason: new FormControl<StockMovementReason>("RESTOCK", [
      Validators.required,
    ]),
    description: new FormControl("", [
      Validators.required,
      Validators.maxLength(1000),
    ]),
  });

  // SKU and barcode are in the label so the search matches them too.
  protected readonly productOptions: readonly SearchSelectOption[] =
    this.data.products.map((p) => ({
      value: p.id,
      label: [
        p.name,
        p.sku,
        p.barcode,
        `${p.stockQuantity} ${p.unitCode} on hand`,
      ]
        .filter(Boolean)
        .join(" · "),
    }));

  // Form values as a signal so the computed preview below re-runs on edits.
  private readonly formValue = toSignal(this.form.valueChanges, {
    initialValue: this.form.getRawValue(),
  });

  private readonly type = computed(
    () => this.formValue().type ?? "ADJUSTMENT_IN",
  );

  protected readonly isAdd = computed(() => this.type() === "ADJUSTMENT_IN");

  protected readonly reasonOptions = computed(() => REASONS[this.type()]);

  protected readonly notePlaceholder = computed(
    () =>
      NOTE_PLACEHOLDERS[this.formValue().reason ?? "OTHER"] ??
      "Why is stock changing?",
  );

  constructor() {
    // Keep the reason valid for the chosen action: Restock only adds stock,
    // Damage and Loss only reduce it.
    this.form.controls.type.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe((type) => {
        const reason = this.form.controls.reason.value;
        if (!REASONS[type].some((option) => option.value === reason)) {
          this.form.controls.reason.setValue(REASONS[type][0].value);
        }
      });
  }

  protected readonly selectedProduct = computed<ProductOption | null>(() => {
    const pId = this.formValue().productId;
    if (!pId) return null;
    return this.data.products.find((p) => p.id === pId) ?? null;
  });

  protected readonly preview = computed(() => {
    const prod = this.selectedProduct();
    if (!prod) return null;

    const rawQty = this.formValue().quantity;
    const qty = Number(rawQty);
    if (!qty || qty <= 0 || Number.isNaN(qty)) return null;

    const isOut = this.type() === "ADJUSTMENT_OUT";
    const currentQty = Number(prod.stockQuantity);
    const newQty = isOut ? currentQty - qty : currentQty + qty;

    const currentVal = prod.inventoryValue ? Number(prod.inventoryValue) : null;
    const currentAvg = prod.averageCost ? Number(prod.averageCost) : null;

    let valueChange: number | null = null;
    let newInventoryValue: number | null = null;
    let newAvgCost: number | null = null;

    if (!isOut) {
      const rawCost = this.formValue().unitCost;
      const enteredCost = Number(rawCost);
      if (rawCost && enteredCost >= 0 && !Number.isNaN(enteredCost)) {
        valueChange = qty * enteredCost;
        if (currentVal !== null) {
          newInventoryValue = currentVal + valueChange;
          newAvgCost = newQty > 0 ? newInventoryValue / newQty : 0;
        } else {
          newInventoryValue = valueChange;
          newAvgCost = newQty > 0 ? newInventoryValue / newQty : 0;
        }
      }
    } else {
      if (currentAvg !== null && currentVal !== null) {
        if (newQty <= 0) {
          valueChange = -currentVal;
          newInventoryValue = 0;
          newAvgCost = 0;
        } else {
          const removed = Math.round(qty * currentAvg * 100) / 100;
          const clamped = Math.min(removed, currentVal);
          valueChange = -clamped;
          newInventoryValue = Math.max(0, currentVal - clamped);
          newAvgCost = newQty > 0 ? newInventoryValue / newQty : 0;
        }
      }
    }

    const hasError = isOut && currentQty < qty;

    return {
      currentQty,
      newQty,
      hasInsufficientStock: hasError,
      unitCode: prod.unitCode,
      valueChange: valueChange !== null ? valueChange.toFixed(2) : null,
      currentVal: currentVal !== null ? currentVal.toFixed(2) : null,
      newInventoryValue:
        newInventoryValue !== null ? newInventoryValue.toFixed(2) : null,
      currentAvg: currentAvg !== null ? currentAvg.toFixed(4) : null,
      newAvgCost: newAvgCost !== null ? newAvgCost.toFixed(4) : null,
    };
  });

  protected submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const prev = this.preview();
    if (prev?.hasInsufficientStock) {
      this.errorMessage.set("Insufficient stock quantity for reduction.");
      return;
    }

    const p = this.selectedProduct();
    if (
      p &&
      !p.allowsFraction &&
      !Number.isInteger(Number(this.form.controls.quantity.value))
    ) {
      this.errorMessage.set("This product does not allow decimal quantities.");
      return;
    }

    if (this.isAdd() && !this.form.controls.unitCost.value) {
      this.errorMessage.set("Enter the unit cost of the stock you are adding.");
      return;
    }

    const adjustment: NewStockAdjustment = {
      productId: this.form.controls.productId.value,
      type: this.form.controls.type.value,
      quantity: this.form.controls.quantity.value!,
      reason: this.form.controls.reason.value!,
      unitCost: this.form.controls.unitCost.value || null,
      description: this.form.controls.description.value!.trim(),
    };

    this.dialogRef.close(adjustment);
  }

  protected cancel(): void {
    this.dialogRef.close(null);
  }
}
