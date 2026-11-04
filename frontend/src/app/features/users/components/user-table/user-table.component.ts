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
import { UserListItem } from "../../user-query.model";

@Component({
  selector: "app-user-table",
  imports: [
    DatePipe,
    AppTableShellComponent,
    TableEmptyRowComponent,
    AppTableRowDirective,
  ],
  templateUrl: "./user-table.component.html",
  host: { class: "flex flex-col min-h-0" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UserTableComponent {
  readonly selectable = input(true);
  readonly users = input<readonly UserListItem[]>([]);
  readonly loading = input(false);
  readonly selectUser = output<UserListItem>();

  protected roleLabel(user: UserListItem): string {
    return user.role === "OWNER"
      ? "Owner"
      : user.role === "CASHIER"
        ? "Cashier"
        : "Admin";
  }
}
