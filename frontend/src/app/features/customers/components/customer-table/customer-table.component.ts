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
import { CustomerListItem } from "../../customer-query.model";

@Component({
  selector: "app-customer-table",
  imports: [
    DatePipe,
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
  readonly selectCustomer = output<CustomerListItem>();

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
