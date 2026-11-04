import {
  ChangeDetectionStrategy,
  Component,
  input,
  output,
} from "@angular/core";
import { DatePipe } from "@angular/common";

import {
  AppTableRowDirective,
  AppTableShellComponent,
  TableEmptyRowComponent,
} from "../../../../shared/components/table-shell";
import { ProductListItem } from "../../product-query.model";

export const LOW_STOCK_LIMIT = 5;

@Component({
  selector: "app-product-table",
  imports: [
    DatePipe,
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
  readonly selectProduct = output<ProductListItem>();

  protected stockLevel(product: ProductListItem): "out" | "low" | "ok" {
    const quantity = Number(product.stockQuantity);
    if (quantity <= 0) {
      return "out";
    }
    return quantity <= LOW_STOCK_LIMIT ? "low" : "ok";
  }
}
