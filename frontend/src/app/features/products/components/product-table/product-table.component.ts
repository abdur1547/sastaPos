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
  TableEmptyRowComponent,
} from "../../../../shared/components/table-shell";
import {
  ProductListItem,
  ProductSort,
  ProductSortField,
} from "../../product-query.model";

export const LOW_STOCK_LIMIT = 5;

@Component({
  selector: "app-product-table",
  imports: [
    DatePipe,
    NgTemplateOutlet,
    MatIconModule,
    AppTableShellComponent,
    TableEmptyRowComponent,
    AppTableRowDirective,
  ],
  templateUrl: "./product-table.component.html",
  host: { class: "flex flex-col min-h-0" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductTableComponent {
  readonly selectable = input(true);
  readonly products = input<readonly ProductListItem[]>([]);
  readonly loading = input(false);
  /** Omit to render static, non-sortable headers. */
  readonly sort = input<ProductSort | null>(null);
  readonly sortChange = output<ProductSort>();
  readonly selectProduct = output<ProductListItem>();

  protected toggleSort(field: ProductSortField): void {
    const current = this.sort();
    this.sortChange.emit({
      field,
      direction:
        current?.field === field && current.direction === "asc"
          ? "desc"
          : "asc",
    });
  }

  protected sortIcon(field: ProductSortField): string {
    const current = this.sort();
    if (current?.field !== field) return "unfold_more";
    return current.direction === "asc" ? "arrow_upward" : "arrow_downward";
  }

  protected ariaSort(
    field: ProductSortField,
  ): "ascending" | "descending" | "none" | null {
    const current = this.sort();
    if (!current) return null;
    if (current.field !== field) return "none";
    return current.direction === "asc" ? "ascending" : "descending";
  }

  protected stockLevel(product: ProductListItem): "out" | "low" | "ok" {
    const quantity = Number(product.stockQuantity);
    if (quantity <= 0) {
      return "out";
    }
    return quantity <= LOW_STOCK_LIMIT ? "low" : "ok";
  }
}
