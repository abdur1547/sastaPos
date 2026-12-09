import {
  ChangeDetectionStrategy,
  Component,
  input,
  output,
} from "@angular/core";
import { DatePipe, NgTemplateOutlet } from "@angular/common";
import { MatIconModule } from "@angular/material/icon";
import { MatButtonModule } from "@angular/material/button";
import { MatMenuModule } from "@angular/material/menu";
import { MatTooltipModule } from "@angular/material/tooltip";
import { RouterLink } from "@angular/router";

import {
  AppTableRowDirective,
  AppTableShellComponent,
} from "../../../../shared/components/table-shell";

import {
  BalanceState,
  Vendor,
  vendorBalanceAmount,
  vendorBalanceLabel,
  vendorBalanceState,
} from "../../vendor.model";
import { VendorSort, VendorSortField } from "../../vendor-query.model";
import { vendorBalanceInWords } from "../../../../shared/utils/number-to-words";

@Component({
  selector: "app-vendor-table",
  imports: [
    DatePipe,
    NgTemplateOutlet,
    RouterLink,
    MatIconModule,
    MatButtonModule,
    MatMenuModule,
    MatTooltipModule,
    AppTableShellComponent,
    AppTableRowDirective,
  ],
  templateUrl: "./vendor-table.component.html",
  host: { class: "flex flex-col min-h-0" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VendorTableComponent {
  readonly vendors = input.required<readonly Vendor[]>();
  readonly loading = input(false);
  readonly selectable = input(true);
  /** Omit to render static, non-sortable headers. */
  readonly sort = input<VendorSort | null>(null);
  readonly sortChange = output<VendorSort>();

  readonly selectVendor = output<Vendor>();
  readonly deleteVendor = output<Vendor>();

  protected toggleSort(field: VendorSortField): void {
    const current = this.sort();
    this.sortChange.emit({
      field,
      direction:
        current?.field === field && current.direction === "asc"
          ? "desc"
          : "asc",
    });
  }

  protected sortIcon(field: VendorSortField): string {
    const current = this.sort();
    if (current?.field !== field) return "unfold_more";
    return current.direction === "asc" ? "arrow_upward" : "arrow_downward";
  }

  protected ariaSort(
    field: VendorSortField,
  ): "ascending" | "descending" | "none" | null {
    const current = this.sort();
    if (!current) return null;
    if (current.field !== field) return "none";
    return current.direction === "asc" ? "ascending" : "descending";
  }

  protected balanceState(vendor: Vendor): BalanceState {
    return vendorBalanceState(vendor.accountBalance);
  }

  protected balanceAmount(vendor: Vendor): string {
    return vendorBalanceAmount(vendor.accountBalance);
  }

  protected balanceLabel(vendor: Vendor): string {
    return vendorBalanceLabel(vendor.accountBalance);
  }

  protected balanceInWords(vendor: Vendor): string {
    return vendorBalanceInWords(vendor.accountBalance);
  }
}
