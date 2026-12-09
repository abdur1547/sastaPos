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
  CustomerListItem,
  CustomerSort,
  CustomerSortField,
} from "../../customer-query.model";

@Component({
  selector: "app-customer-table",
  imports: [
    DatePipe,
    NgTemplateOutlet,
    MatIconModule,
    AppTableShellComponent,
    TableEmptyRowComponent,
    AppTableRowDirective,
  ],
  templateUrl: "./customer-table.component.html",
  host: { class: "flex flex-col min-h-0" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CustomerTableComponent {
  readonly selectable = input(true);
  readonly customers = input<readonly CustomerListItem[]>([]);
  readonly loading = input(false);
  /** Omit to render static, non-sortable headers. */
  readonly sort = input<CustomerSort | null>(null);
  readonly sortChange = output<CustomerSort>();
  readonly selectCustomer = output<CustomerListItem>();

  protected toggleSort(field: CustomerSortField): void {
    const current = this.sort();
    this.sortChange.emit({
      field,
      direction:
        current?.field === field && current.direction === "asc"
          ? "desc"
          : "asc",
    });
  }

  protected sortIcon(field: CustomerSortField): string {
    const current = this.sort();
    if (current?.field !== field) return "unfold_more";
    return current.direction === "asc" ? "arrow_upward" : "arrow_downward";
  }

  protected ariaSort(
    field: CustomerSortField,
  ): "ascending" | "descending" | "none" | null {
    const current = this.sort();
    if (!current) return null;
    if (current.field !== field) return "none";
    return current.direction === "asc" ? "ascending" : "descending";
  }

  protected balanceState(
    customer: CustomerListItem,
  ): "owes" | "credit" | "settled" {
    const balance = Number(customer.accountBalance);
    if (balance > 0) {
      return "owes";
    }
    return balance < 0 ? "credit" : "settled";
  }

  protected absoluteBalance(customer: CustomerListItem): string {
    return customer.accountBalance.replace("-", "");
  }
}
