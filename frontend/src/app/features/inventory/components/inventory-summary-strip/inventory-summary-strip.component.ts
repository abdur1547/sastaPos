import { ChangeDetectionStrategy, Component, input } from "@angular/core";
import { MatIconModule } from "@angular/material/icon";

import { InventorySummary } from "../../models/inventory.model";

@Component({
  selector: "app-inventory-summary-strip",
  imports: [MatIconModule],
  template: `
    <section class="strip" aria-label="Inventory summary for current filters">
      <div class="card is-primary">
        <span class="label">Total Movements</span>
        <span class="value">{{ summary().movementCount }}</span>
        <span class="hint">Activity journal rows</span>
      </div>

      @for (unit of summary().quantitiesByUnit; track unit.unitId) {
        <div class="card card-unit">
          <span class="label">Qty ({{ unit.unitCode }})</span>
          <span class="value">{{ unit.netQuantity }}</span>
          <span class="hint"
            >+{{ unit.quantityIn }} in / -{{ unit.quantityOut }} out</span
          >
        </div>
      }

      <div class="card card-value">
        <span class="label">Net Value Change</span>
        <span class="value" [class.val-negative]="summary().netInventoryValue?.startsWith('-')">
          Rs {{ summary().netInventoryValue }}
        </span>
        <span class="hint">+Rs {{ summary().inventoryValueIn }} in / -Rs {{ summary().inventoryValueOut }} out</span>
      </div>

      <div class="card card-unknown" [class.is-warning]="summary().unknownCostCount > 0">
        <div class="flex items-center gap-1">
          <span class="label">Unknown Cost</span>
          @if (summary().unknownCostCount > 0) {
            <span class="warning-pill">
              <mat-icon class="pill-icon">warning</mat-icon> Warning
            </span>
          }
        </div>
        <span class="value" [class.text-danger]="summary().unknownCostCount > 0">
          {{ summary().unknownCostCount }}
        </span>
        <span class="hint">
          {{
            summary().unknownCostCount > 0
              ? summary().unknownCostCount + ' unvalued movement(s)'
              : 'All transactions valued'
          }}
        </span>
      </div>
    </section>

    @if (summary().productHistory; as p) {
      <div class="product-history-box" aria-label="Product valuation detail">
        <div class="product-header">
          <mat-icon class="box-icon">inventory_2</mat-icon>
          <span class="product-name">{{ p.productName }}</span>
          <span class="product-badge">Product stock audit</span>
        </div>
        <div class="product-metrics">
          <div>
            <span class="metric-label">Current on-hand</span>
            <span class="metric-val">{{ p.currentStockQuantity }}</span>
          </div>
          <div>
            <span class="metric-label">Current valuation</span>
            <span class="metric-val">
              {{
                p.currentInventoryValue
                  ? "Rs " + p.currentInventoryValue
                  : "UNKNOWN"
              }}
            </span>
          </div>
          <div>
            <span class="metric-label">Average cost</span>
            <span class="metric-val">
              {{
                p.currentAverageCost ? "Rs " + p.currentAverageCost : "UNKNOWN"
              }}
            </span>
          </div>
          @if (p.openingQuantity !== null) {
            <div>
              <span class="metric-label">Period opening</span>
              <span class="metric-val">{{ p.openingQuantity }}</span>
            </div>
          }
          @if (p.closingQuantity !== null) {
            <div>
              <span class="metric-label">Period closing</span>
              <span class="metric-val">{{ p.closingQuantity }}</span>
            </div>
          }
        </div>
      </div>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 12px;
      width: 100%;
      max-width: 100%;
      min-width: 0;
    }

    .strip {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(170px, 1fr));
      gap: 12px;
      width: 100%;
      max-width: 100%;
      min-width: 0;
    }

    .card {
      display: grid;
      gap: 2px;
      padding: 12px 16px;
      border: 1px solid var(--border-subtle);
      border-left: 4px solid var(--border-subtle);
      border-radius: 8px;
      background: #fff;
    }

    .card.is-primary {
      border-left-color: var(--accent-teal);
    }
    .card.is-warning {
      border-left-color: #ef4444;
      background: #fef2f2;
    }

    .warning-pill {
      display: inline-flex;
      align-items: center;
      gap: 2px;
      padding: 1px 6px;
      font-size: 10px;
      font-weight: 800;
      color: #b91c1c;
      background: #fee2e2;
      border-radius: 9999px;
      text-transform: uppercase;
    }

    .pill-icon {
      font-size: 12px;
      width: 12px;
      height: 12px;
    }

    .text-danger {
      color: #b91c1c !important;
    }

    .val-negative {
      color: #dc2626;
    }

    .label {
      color: var(--ink-muted);
      font-size: 11px;
      font-weight: 800;
      letter-spacing: 0.06em;
      text-transform: uppercase;
    }

    .value {
      color: var(--ink-strong);
      font-size: 20px;
      font-weight: 800;
      font-variant-numeric: tabular-nums;
    }

    .hint {
      color: var(--ink-muted);
      font-size: 12px;
    }

    .product-history-box {
      background: #fff;
      border: 1px solid var(--border-subtle);
      border-radius: 8px;
      padding: 14px 18px;
      display: grid;
      gap: 12px;
    }

    .product-header {
      display: flex;
      align-items: center;
      gap: 8px;
    }

    .box-icon {
      color: var(--accent-teal);
      font-size: 20px;
      width: 20px;
      height: 20px;
    }

    .product-name {
      font-weight: 800;
      font-size: 15px;
      color: var(--ink-strong);
    }

    .product-badge {
      font-size: 11px;
      font-weight: 700;
      text-transform: uppercase;
      background: #e6fffa;
      color: #0f766e;
      padding: 2px 8px;
      border-radius: 9999px;
    }

    .product-metrics {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
      gap: 12px;
      padding-top: 8px;
      border-top: 1px solid var(--border-subtle);
    }

    .metric-label {
      display: block;
      color: var(--ink-muted);
      font-size: 11px;
      font-weight: 700;
      text-transform: uppercase;
    }

    .metric-val {
      font-size: 16px;
      font-weight: 800;
      color: var(--ink-strong);
      font-variant-numeric: tabular-nums;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventorySummaryStripComponent {
  readonly summary = input.required<InventorySummary>();
}
