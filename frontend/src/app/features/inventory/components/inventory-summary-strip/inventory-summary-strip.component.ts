import { ChangeDetectionStrategy, Component, input } from "@angular/core";
import { MatIconModule } from "@angular/material/icon";

import { InventorySummary } from "../../models/inventory.model";

@Component({
  selector: "app-inventory-summary-strip",
  imports: [MatIconModule],
  host: {
    class: "grid gap-3 w-full max-w-full min-w-0",
  },
  template: `
    <section class="strip grid grid-cols-[repeat(auto-fit,minmax(170px,1fr))] gap-3 w-full max-w-full min-w-0" aria-label="Inventory summary for current filters">
      <div class="card is-primary grid gap-0.5 rounded-lg border border-slate-200 border-l-4 border-l-teal-500 bg-white px-4 py-3">
        <span class="label text-[11px] font-extrabold uppercase tracking-wider text-slate-500">Total Movements</span>
        <span class="value text-[20px] font-extrabold tabular-nums text-slate-900">{{ summary().movementCount }}</span>
        <span class="hint text-xs text-slate-500">Activity journal rows</span>
      </div>

      @for (unit of summary().quantitiesByUnit; track unit.unitId) {
        <div class="card card-unit grid gap-0.5 rounded-lg border border-slate-200 border-l-4 border-l-slate-200 bg-white px-4 py-3">
          <span class="label text-[11px] font-extrabold uppercase tracking-wider text-slate-500">Qty ({{ unit.unitCode }})</span>
          <span class="value text-[20px] font-extrabold tabular-nums text-slate-900">{{ unit.netQuantity }}</span>
          <span class="hint text-xs text-slate-500"
            >+{{ unit.quantityIn }} in / -{{ unit.quantityOut }} out</span
          >
        </div>
      }

      <div class="card card-value grid gap-0.5 rounded-lg border border-slate-200 border-l-4 border-l-slate-200 bg-white px-4 py-3">
        <span class="label text-[11px] font-extrabold uppercase tracking-wider text-slate-500">Net Value Change</span>
        <span
          class="value text-[20px] font-extrabold tabular-nums text-slate-900"
          [class.val-negative]="summary().netInventoryValue?.startsWith('-')"
          [class.text-red-600]="summary().netInventoryValue?.startsWith('-')"
        >
          Rs {{ summary().netInventoryValue }}
        </span>
        <span class="hint text-xs text-slate-500">+Rs {{ summary().inventoryValueIn }} in / -Rs {{ summary().inventoryValueOut }} out</span>
      </div>

      <div
        class="card card-unknown grid gap-0.5 rounded-lg border border-slate-200 border-l-4 bg-white px-4 py-3"
        [class.is-warning]="summary().unknownCostCount > 0"
        [class.border-l-red-500]="summary().unknownCostCount > 0"
        [class.bg-red-50]="summary().unknownCostCount > 0"
        [class.border-l-slate-200]="summary().unknownCostCount <= 0"
      >
        <div class="flex items-center gap-1">
          <span class="label text-[11px] font-extrabold uppercase tracking-wider text-slate-500">Unknown Cost</span>
          @if (summary().unknownCostCount > 0) {
            <span class="warning-pill inline-flex items-center gap-0.5 rounded-full bg-red-100 px-1.5 py-px text-[10px] font-extrabold uppercase text-red-700">
              <mat-icon class="pill-icon !h-3 !w-3 !text-[12px]">warning</mat-icon> Warning
            </span>
          }
        </div>
        <span
          class="value text-[20px] font-extrabold tabular-nums text-slate-900"
          [class.text-danger]="summary().unknownCostCount > 0"
          [class.!text-red-700]="summary().unknownCostCount > 0"
        >
          {{ summary().unknownCostCount }}
        </span>
        <span class="hint text-xs text-slate-500">
          {{
            summary().unknownCostCount > 0
              ? summary().unknownCostCount + ' unvalued movement(s)'
              : 'All transactions valued'
          }}
        </span>
      </div>
    </section>

    @if (summary().productHistory; as p) {
      <div class="product-history-box grid gap-3 rounded-lg border border-slate-200 bg-white p-4" aria-label="Product valuation detail">
        <div class="product-header flex items-center gap-2">
          <mat-icon class="box-icon !h-5 !w-5 !text-[20px] text-teal-600">inventory_2</mat-icon>
          <span class="product-name text-[15px] font-extrabold text-slate-900">{{ p.productName }}</span>
          <span class="product-badge rounded-full bg-teal-50 px-2 py-0.5 text-[11px] font-bold uppercase text-teal-700">Product stock audit</span>
        </div>
        <div class="product-metrics grid grid-cols-[repeat(auto-fit,minmax(140px,1fr))] gap-3 border-t border-slate-200 pt-2">
          <div>
            <span class="metric-label block text-[11px] font-bold uppercase text-slate-500">Current on-hand</span>
            <span class="metric-val text-base font-extrabold tabular-nums text-slate-900">{{ p.currentStockQuantity }}</span>
          </div>
          <div>
            <span class="metric-label block text-[11px] font-bold uppercase text-slate-500">Current valuation</span>
            <span class="metric-val text-base font-extrabold tabular-nums text-slate-900">
              {{
                p.currentInventoryValue
                  ? "Rs " + p.currentInventoryValue
                  : "UNKNOWN"
              }}
            </span>
          </div>
          <div>
            <span class="metric-label block text-[11px] font-bold uppercase text-slate-500">Average cost</span>
            <span class="metric-val text-base font-extrabold tabular-nums text-slate-900">
              {{
                p.currentAverageCost ? "Rs " + p.currentAverageCost : "UNKNOWN"
              }}
            </span>
          </div>
          @if (p.openingQuantity !== null) {
            <div>
              <span class="metric-label block text-[11px] font-bold uppercase text-slate-500">Period opening</span>
              <span class="metric-val text-base font-extrabold tabular-nums text-slate-900">{{ p.openingQuantity }}</span>
            </div>
          }
          @if (p.closingQuantity !== null) {
            <div>
              <span class="metric-label block text-[11px] font-bold uppercase text-slate-500">Period closing</span>
              <span class="metric-val text-base font-extrabold tabular-nums text-slate-900">{{ p.closingQuantity }}</span>
            </div>
          }
        </div>
      </div>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventorySummaryStripComponent {
  readonly summary = input.required<InventorySummary>();
}
