import {
  ChangeDetectionStrategy,
  Component,
  input,
  output,
} from "@angular/core";
import { DatePipe, NgTemplateOutlet } from "@angular/common";
import { MatIconModule } from "@angular/material/icon";
import { MatProgressSpinnerModule } from "@angular/material/progress-spinner";

import {
  AppTableRowDirective,
  AppTableShellComponent,
  TableEmptyRowComponent,
} from "../../../../shared/components/table-shell";
import { UserListItem, UserSort, UserSortField } from "../../user-query.model";

@Component({
  selector: "app-user-table",
  imports: [
    DatePipe,
    NgTemplateOutlet,
    MatIconModule,
    MatProgressSpinnerModule,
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
  /** Omit to render static, non-sortable headers. */
  readonly sort = input<UserSort | null>(null);
  readonly sortChange = output<UserSort>();
  readonly selectUser = output<UserListItem>();

  protected toggleSort(field: UserSortField): void {
    const current = this.sort();
    this.sortChange.emit({
      field,
      direction:
        current?.field === field && current.direction === "asc"
          ? "desc"
          : "asc",
    });
  }

  protected sortIcon(field: UserSortField): string {
    const current = this.sort();
    if (current?.field !== field) return "unfold_more";
    return current.direction === "asc" ? "arrow_upward" : "arrow_downward";
  }

  protected ariaSort(
    field: UserSortField,
  ): "ascending" | "descending" | "none" | null {
    const current = this.sort();
    if (!current) return null;
    if (current.field !== field) return "none";
    return current.direction === "asc" ? "ascending" : "descending";
  }

  protected roleLabel(user: UserListItem): string {
    return user.role === "OWNER"
      ? "Owner"
      : user.role === "CASHIER"
        ? "Cashier"
        : "Admin";
  }
}
