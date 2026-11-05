import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
} from "@angular/core";
import { toObservable, toSignal } from "@angular/core/rxjs-interop";
import { DatePipe } from "@angular/common";
import { RouterLink } from "@angular/router";
import { MatButtonModule } from "@angular/material/button";
import { MatButtonToggleModule } from "@angular/material/button-toggle";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatMenuModule } from "@angular/material/menu";
import { MatPaginatorModule, PageEvent } from "@angular/material/paginator";
import { MatSelectModule } from "@angular/material/select";
import { catchError, map, of, startWith, switchMap } from "rxjs";

import { AppTableShellComponent } from "../../../../shared/components/table-shell";
import { AuthService } from "../../../../core/auth/auth.service";
import { InventoryService } from "../../inventory.service";
import {
  DatePreset,
  DEFAULT_STOCK_ADJUSTMENT_FILTERS,
  EMPTY_STOCK_ADJUSTMENT_SUMMARY,
  PAGE_SIZE_OPTIONS,
  ProductOption,
  StockAdjustmentAuditItem,
  StockAdjustmentFilters,
  StockMovementReason,
} from "../../models/inventory.model";

interface AuditPageState {
  readonly items: readonly StockAdjustmentAuditItem[];
  readonly total: number;
  readonly loading: boolean;
  readonly error: string;
}

@Component({
  selector: "app-stocktake-audit-page",
  imports: [
    DatePipe,
    RouterLink,
    MatIconModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatMenuModule,
    MatPaginatorModule,
    AppTableShellComponent,
  ],
  templateUrl: "./stocktake-audit.page.html",
  styleUrl: "./stocktake-audit.page.css",
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StocktakeAuditPage {
  private readonly inventory = inject(InventoryService);
  protected readonly auth = inject(AuthService);

  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly filters = signal<StockAdjustmentFilters>(
    DEFAULT_STOCK_ADJUSTMENT_FILTERS,
  );
  protected readonly pageIndex = signal<number>(0);
  protected readonly pageSize = signal<number>(20);

  protected readonly presets: readonly [DatePreset, string][] = [
    ["all", "All time"],
    ["today", "Today"],
    ["yesterday", "Yesterday"],
    ["last7", "Last 7 days"],
    ["thisMonth", "This month"],
    ["lastMonth", "Last month"],
    ["custom", "Custom period"],
  ];

  protected readonly products = toSignal(
    this.inventory
      .watchProducts()
      .pipe(catchError(() => of<readonly ProductOption[]>([]))),
    { initialValue: [] },
  );

  private readonly pageState = toSignal(
    toObservable(
      computed(() => ({
        filters: this.filters(),
        pageIndex: this.pageIndex(),
        pageSize: this.pageSize(),
      })),
    ).pipe(
      switchMap(({ filters, pageIndex, pageSize }) =>
        this.inventory.watchAuditPage(filters, { pageIndex, pageSize }).pipe(
          map(
            (res): AuditPageState => ({
              items: res.items,
              total: res.total,
              loading: false,
              error: "",
            }),
          ),
          startWith<AuditPageState>({
            items: [],
            total: 0,
            loading: true,
            error: "",
          }),
          catchError((err: unknown) =>
            of<AuditPageState>({
              items: [],
              total: 0,
              loading: false,
              error:
                err instanceof Error
                  ? err.message
                  : "Could not load stock adjustment audit records.",
            }),
          ),
        ),
      ),
    ),
    {
      initialValue: {
        items: [],
        total: 0,
        loading: true,
        error: "",
      },
    },
  );

  protected readonly summary = toSignal(
    toObservable(this.filters).pipe(
      switchMap((filters) =>
        this.inventory
          .watchAuditSummary(filters)
          .pipe(catchError(() => of(EMPTY_STOCK_ADJUSTMENT_SUMMARY))),
      ),
    ),
    { initialValue: EMPTY_STOCK_ADJUSTMENT_SUMMARY },
  );

  protected readonly items = computed(() => this.pageState()?.items ?? []);
  protected readonly total = computed(() => this.pageState()?.total ?? 0);
  protected readonly loading = computed(
    () => this.pageState()?.loading ?? false,
  );
  protected readonly error = computed(() => this.pageState()?.error ?? "");

  onSearchChange(search: string): void {
    this.filters.update((f) => ({ ...f, search }));
    this.pageIndex.set(0);
  }

  onDirectionChange(direction: "ALL" | "IN" | "OUT"): void {
    this.filters.update((f) => ({ ...f, direction }));
    this.pageIndex.set(0);
  }

  onPresetChange(datePreset: DatePreset): void {
    this.filters.update((f) => ({ ...f, datePreset }));
    this.pageIndex.set(0);
  }

  onCustomFromChange(customFrom: string): void {
    this.filters.update((f) => ({ ...f, customFrom }));
    this.pageIndex.set(0);
  }

  onCustomToChange(customTo: string): void {
    this.filters.update((f) => ({ ...f, customTo }));
    this.pageIndex.set(0);
  }

  onProductChange(productId: string): void {
    this.filters.update((f) => ({ ...f, productId }));
    this.pageIndex.set(0);
  }

  onReasonChange(reason: StockMovementReason | "ALL"): void {
    this.filters.update((f) => ({ ...f, reason }));
    this.pageIndex.set(0);
  }

  resetFilters(): void {
    this.filters.set(DEFAULT_STOCK_ADJUSTMENT_FILTERS);
    this.pageIndex.set(0);
  }

  onPage(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
  }

  exportCsv(): void {
    void this.inventory.exportAuditCsv(this.items(), this.summary());
  }

  printReport(): void {
    void this.inventory.printAuditReport(this.items(), this.summary());
  }
}
