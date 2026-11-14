import { ChangeDetectionStrategy, Component, input } from "@angular/core";
import { MatIconModule } from "@angular/material/icon";

import { SaleRegisterSummary } from "../../models/sale-register.model";

/** Totals for everything the current filters match, not just the visible page. */
@Component({
  selector: "app-sale-summary-strip",
  imports: [MatIconModule],
  template: `
    <section class="strip grid grid-cols-[repeat(auto-fit,minmax(170px,1fr))] gap-3" aria-label="Sales summary for the current filters">
      <div class="card is-primary grid gap-0.5 rounded-lg border border-slate-200 border-l-4 border-l-teal-500 bg-white px-4 py-3">
        <span class="label text-[11px] font-extrabold uppercase tracking-wider text-slate-500">Net sales</span>
        <span class="value text-[22px] font-extrabold tabular-nums text-slate-900">Rs {{ summary().netSales }}</span>
        <span class="hint text-xs text-slate-500"
          >{{ summary().saleCount }} sale{{
            summary().saleCount === 1 ? "" : "s"
          }}</span
        >
      </div>
      <div class="card grid gap-0.5 rounded-lg border border-slate-200 border-l-4 border-l-slate-200 bg-white px-4 py-3">
        <span class="label text-[11px] font-extrabold uppercase tracking-wider text-slate-500">Collected</span>
        <span class="value text-[22px] font-extrabold tabular-nums text-slate-900">Rs {{ summary().collected }}</span>
        <span class="hint text-xs text-slate-500">Cash and bank received</span>
      </div>
      <div
        class="card grid gap-0.5 rounded-lg border border-slate-200 border-l-4 bg-white px-4 py-3"
        [class.is-warning]="hasOutstanding()"
        [class.border-l-amber-500]="hasOutstanding()"
        [class.border-l-slate-200]="!hasOutstanding()"
      >
        <span class="label text-[11px] font-extrabold uppercase tracking-wider text-slate-500">Payment due</span>
        <span class="value text-[22px] font-extrabold tabular-nums text-slate-900">Rs {{ summary().outstanding }}</span>
        <span class="hint text-xs text-slate-500">Still owed by customers</span>
      </div>
      <div class="card grid gap-0.5 rounded-lg border border-slate-200 border-l-4 border-l-slate-200 bg-white px-4 py-3">
        <span class="label text-[11px] font-extrabold uppercase tracking-wider text-slate-500">Average sale</span>
        <span class="value text-[22px] font-extrabold tabular-nums text-slate-900">Rs {{ summary().averageSale }}</span>
        <span class="hint text-xs text-slate-500">Per completed sale</span>
      </div>
      <div
        class="card grid gap-0.5 rounded-lg border border-slate-200 border-l-4 bg-white px-4 py-3"
        [class.is-danger]="summary().voidedCount > 0"
        [class.border-l-rose-500]="summary().voidedCount > 0"
        [class.border-l-slate-200]="summary().voidedCount <= 0"
      >
        <span class="label text-[11px] font-extrabold uppercase tracking-wider text-slate-500">Voided</span>
        <span class="value text-[22px] font-extrabold tabular-nums text-slate-900">{{ summary().voidedCount }}</span>
        <span class="hint text-xs text-slate-500">Rs {{ summary().voidedAmount }} reversed</span>
      </div>
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SaleSummaryStripComponent {
  readonly summary = input.required<SaleRegisterSummary>();

  protected hasOutstanding(): boolean {
    return Number(this.summary().outstanding) > 0;
  }
}
