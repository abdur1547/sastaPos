import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  input,
  output,
} from "@angular/core";
import { takeUntilDestroyed } from "@angular/core/rxjs-interop";
import { SearchSelectComponent } from "../../../../shared/components/search-select/search-select.component";
import { toUnitSelectOptions } from "../../../products/product-lookup.model";
import { FormControl, FormGroup, ReactiveFormsModule } from "@angular/forms";
import { MatButtonModule } from "@angular/material/button";
import { MatButtonToggleModule } from "@angular/material/button-toggle";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatSelectModule } from "@angular/material/select";

import {
  DatePreset,
  DEFAULT_INVENTORY_FILTERS,
  InventoryFilters,
  ProductOption,
  StockMovementReason,
  StockMovementType,
  UnitOfMeasureOption,
} from "../../models/inventory.model";

@Component({
  selector: "app-inventory-filters",
  imports: [
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    SearchSelectComponent,
  ],
  templateUrl: "./inventory-filters.component.html",
  host: { class: "block" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryFiltersComponent {
  readonly initialFilters = input<InventoryFilters>(DEFAULT_INVENTORY_FILTERS);
  readonly products = input<readonly ProductOption[]>([]);
  readonly units = input<readonly UnitOfMeasureOption[]>([]);
  protected readonly unitOptions = computed(() =>
    toUnitSelectOptions(this.units()),
  );
  readonly filtersChange = output<InventoryFilters>();

  protected readonly presets: readonly [DatePreset, string][] = [
    ["all", "All time"],
    ["today", "Today"],
    ["yesterday", "Yesterday"],
    ["last7", "Last 7 days"],
    ["thisMonth", "This month"],
    ["lastMonth", "Last month"],
    ["custom", "Custom period"],
  ];

  protected readonly form = new FormGroup({
    search: new FormControl("", { nonNullable: true }),
    datePreset: new FormControl<DatePreset>("all", { nonNullable: true }),
    customFrom: new FormControl("", { nonNullable: true }),
    customTo: new FormControl("", { nonNullable: true }),
    productId: new FormControl("", { nonNullable: true }),
    unitOfMeasureId: new FormControl("", { nonNullable: true }),
    type: new FormControl<StockMovementType | "ALL">("ALL", {
      nonNullable: true,
    }),
    direction: new FormControl<"ALL" | "IN" | "OUT">("ALL", {
      nonNullable: true,
    }),
    reason: new FormControl<StockMovementReason | "ALL">("ALL", {
      nonNullable: true,
    }),
    costStatus: new FormControl<"ALL" | "KNOWN" | "UNKNOWN">("ALL", {
      nonNullable: true,
    }),
    reversalOnly: new FormControl(false, { nonNullable: true }),
  });

  constructor() {
    effect(() => {
      const init = this.initialFilters();
      this.form.patchValue(init, { emitEvent: false });
    });

    this.form.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      this.emitCurrent();
    });
  }

  protected isCustom(): boolean {
    return this.form.controls.datePreset.value === "custom";
  }

  protected selectPreset(preset: DatePreset): void {
    this.form.controls.datePreset.setValue(preset);
  }

  protected toggleReversals(): void {
    const curr = this.form.controls.reversalOnly.value;
    this.form.controls.reversalOnly.setValue(!curr);
  }

  protected toggleUnknownCost(): void {
    const curr = this.form.controls.costStatus.value;
    this.form.controls.costStatus.setValue(
      curr === "UNKNOWN" ? "ALL" : "UNKNOWN",
    );
  }

  protected reset(): void {
    this.form.reset(DEFAULT_INVENTORY_FILTERS);
  }

  private emitCurrent(): void {
    const raw = this.form.getRawValue();
    this.filtersChange.emit(raw);
  }
}
