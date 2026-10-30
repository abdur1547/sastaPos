import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import {
  MAT_DIALOG_DATA,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';

import {
  NewStockAdjustment,
  ProductOption,
  StockMovementReason,
} from '../../models/inventory.model';

export interface AdjustmentDialogData {
  readonly products: readonly ProductOption[];
  readonly preselectedProductId?: string;
}

@Component({
  selector: 'app-inventory-adjustment-dialog',
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
  ],
  templateUrl: './inventory-adjustment-dialog.component.html',
  styleUrl: './inventory-adjustment-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryAdjustmentDialogComponent {
  private readonly dialogRef = inject(MatDialogRef<InventoryAdjustmentDialogComponent>);
  protected readonly data = inject<AdjustmentDialogData>(MAT_DIALOG_DATA);

  protected readonly errorMessage = signal('');
  protected readonly saving = signal(false);

  protected readonly form = new FormGroup({
    productId: new FormControl(this.data.preselectedProductId ?? '', [
      Validators.required,
    ]),
    type: new FormControl<'ADJUSTMENT_IN' | 'ADJUSTMENT_OUT'>('ADJUSTMENT_IN', {
      nonNullable: true,
    }),
    quantity: new FormControl('', [
      Validators.required,
      Validators.pattern(/^\d+(\.\d{1,2})?$/),
    ]),
    unitCost: new FormControl('', [
      Validators.pattern(/^\d+(\.\d{1,6})?$/),
    ]),
    reason: new FormControl<StockMovementReason>('STOCKTAKE', [
      Validators.required,
    ]),
    description: new FormControl('', [
      Validators.required,
      Validators.maxLength(1000),
    ]),
  });

  protected readonly selectedProduct = computed<ProductOption | null>(() => {
    const pId = this.form.controls.productId.value;
    if (!pId) return null;
    return this.data.products.find((p) => p.id === pId) ?? null;
  });

  protected readonly preview = computed(() => {
    const prod = this.selectedProduct();
    if (!prod) return null;

    const rawQty = this.form.controls.quantity.value;
    const qty = Number(rawQty);
    if (!qty || qty <= 0 || Number.isNaN(qty)) return null;

    const type = this.form.controls.type.value;
    const isOut = type === 'ADJUSTMENT_OUT';
    const currentQty = Number(prod.stockQuantity);
    const newQty = isOut ? currentQty - qty : currentQty + qty;

    const currentVal = prod.inventoryValue ? Number(prod.inventoryValue) : null;
    const currentAvg = prod.averageCost ? Number(prod.averageCost) : null;

    let valueChange: number | null = null;
    let newInventoryValue: number | null = null;
    let newAvgCost: number | null = null;

    if (!isOut) {
      const enteredCost = Number(this.form.controls.unitCost.value);
      if (enteredCost >= 0 && !Number.isNaN(enteredCost)) {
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
      newInventoryValue: newInventoryValue !== null ? newInventoryValue.toFixed(2) : null,
      currentAvg: currentAvg !== null ? currentAvg.toFixed(4) : null,
      newAvgCost: newAvgCost !== null ? newAvgCost.toFixed(4) : null,
    };
  });

  protected isAdd(): boolean {
    return this.form.controls.type.value === 'ADJUSTMENT_IN';
  }

  protected submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const prev = this.preview();
    if (prev?.hasInsufficientStock) {
      this.errorMessage.set('Insufficient stock quantity for reduction.');
      return;
    }

    const p = this.selectedProduct();
    if (p && !p.allowsFraction && !Number.isInteger(Number(this.form.controls.quantity.value))) {
      this.errorMessage.set('This product does not allow decimal quantities.');
      return;
    }

    if (this.isAdd() && !this.form.controls.unitCost.value) {
      this.errorMessage.set('Unit cost is required for manual stock addition.');
      return;
    }

    const adjustment: NewStockAdjustment = {
      productId: this.form.controls.productId.value!,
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

