import {
  ChangeDetectionStrategy,
  Component,
  input,
  output,
} from "@angular/core";
import { DatePipe, NgTemplateOutlet } from "@angular/common";
import { MatIconModule } from "@angular/material/icon";

import {
  AppTableRowDirective,
  AppTableShellComponent,
} from "../../../../shared/components/table-shell";

import {
  InventorySort,
  InventorySortField,
  StockMovementItem,
} from "../../models/inventory.model";

@Component({
  selector: "app-inventory-table",
  imports: [
    DatePipe,
    NgTemplateOutlet,
    MatIconModule,
    AppTableShellComponent,
    AppTableRowDirective,
  ],
  templateUrl: "./inventory-table.component.html",
  host: { class: "flex flex-col min-h-0" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryTableComponent {
  readonly movements = input.required<readonly StockMovementItem[]>();
  readonly loading = input<boolean>(false);
  readonly sort = input.required<InventorySort>();

  readonly sortChange = output<InventorySort>();
  readonly selectMovement = output<StockMovementItem>();

  protected readonly columnCount = 15;

  protected toggleSort(field: InventorySortField): void {
    const current = this.sort();
    if (current.field === field) {
      this.sortChange.emit({
        field,
        direction: current.direction === "asc" ? "desc" : "asc",
      });
    } else {
      this.sortChange.emit({ field, direction: "desc" });
    }
  }

  protected sortIcon(field: InventorySortField): string {
    const current = this.sort();
    if (current.field !== field) return "unfold_more";
    return current.direction === "asc" ? "arrow_upward" : "arrow_downward";
  }

  protected ariaSort(
    field: InventorySortField,
  ): "ascending" | "descending" | "none" {
    const current = this.sort();
    if (current.field !== field) return "none";
    return current.direction === "asc" ? "ascending" : "descending";
  }

  protected formatUnitCost(cost: string | null): string {
    if (!cost) return "—";
    const n = Number(cost);
    if (Number.isNaN(n)) return cost;
    return n.toFixed(6);
  }
}
