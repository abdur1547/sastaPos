import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from "@angular/core";
import { toObservable, toSignal } from "@angular/core/rxjs-interop";
import { DatePipe } from "@angular/common";
import { ActivatedRoute, Router } from "@angular/router";
import { MatButtonModule } from "@angular/material/button";
import { MatButtonToggleModule } from "@angular/material/button-toggle";
import { MatDialog } from "@angular/material/dialog";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatMenuModule } from "@angular/material/menu";
import { MatPaginatorModule, PageEvent } from "@angular/material/paginator";
import { MatSelectModule } from "@angular/material/select";
import { MatTooltipModule } from "@angular/material/tooltip";
import {
  catchError,
  firstValueFrom,
  map,
  of,
  startWith,
  switchMap,
} from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { AppTableShellComponent } from "../../../../shared/components/table-shell";
import { InventoryAdjustmentDialogComponent } from "../../components/inventory-adjustment-dialog/inventory-adjustment-dialog.component";
import { InventoryFiltersComponent } from "../../components/inventory-filters/inventory-filters.component";
import { InventorySummaryStripComponent } from "../../components/inventory-summary-strip/inventory-summary-strip.component";
import { InventoryTableComponent } from "../../components/inventory-table/inventory-table.component";
import { StockMovementDetailDialogComponent } from "../../components/stock-movement-detail-dialog/stock-movement-detail-dialog.component";
import {
  InventoryService,
  resolveInventoryReportDates,
} from "../../inventory.service";
import { InventoryState } from "../../inventory.state";
import {
  DatePreset,
  DEFAULT_STOCK_ADJUSTMENT_FILTERS,
  EMPTY_INVENTORY_SUMMARY,
  EMPTY_STOCK_ADJUSTMENT_SUMMARY,
  InventoryFilters,
  InventoryPage as InventoryPageModel,
  InventorySort,
  PAGE_SIZE_OPTIONS,
  ProductOption,
  StockAdjustmentAuditItem,
  StockAdjustmentFilters,
  StockMovementItem,
  StockMovementReason,
  UnitOfMeasureOption,
} from "../../models/inventory.model";
import { InventoryApiService } from "../../services/inventory-api.service";

export type InventoryViewMode = "ledger" | "audit";

interface PageState {
  readonly page: InventoryPageModel;
  readonly loading: boolean;
  readonly error: string;
}

interface AuditPageState {
  readonly items: readonly StockAdjustmentAuditItem[];
  readonly total: number;
  readonly loading: boolean;
  readonly error: string;
}

const EMPTY_PAGE: InventoryPageModel = { items: [], total: 0 };

@Component({
  selector: "app-inventory-page",
  imports: [
    DatePipe,
    MatIconModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatMenuModule,
    MatPaginatorModule,
    MatTooltipModule,
    AppTableShellComponent,
    InventorySummaryStripComponent,
    InventoryFiltersComponent,
    InventoryTableComponent,
  ],
  templateUrl: "./inventory.page.html",
  // Fixed height, like the product list: the table scrolls, not the page.
  host: {
    class:
      "flex flex-col gap-4 w-full max-w-full min-w-0 box-border min-h-[640px] h-[calc(100dvh-76px-88px)] max-[720px]:h-auto",
  },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router, { optional: true });
  private readonly dialog = inject(MatDialog);
  private readonly inventory = inject(InventoryService);
  private readonly apiService = inject(InventoryApiService);
  private readonly fileExport = inject(FileExportService);
  private readonly onlineService = inject(OnlineService);
  protected readonly auth = inject(AuthService);
  protected readonly state = inject(InventoryState);

  protected readonly activeView = signal<InventoryViewMode>("ledger");
  protected readonly isOnline = this.onlineService.online;
  protected readonly isExporting = signal(false);
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly successMessage = signal("");
  protected readonly errorMessage = signal("");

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

  protected readonly units = toSignal(
    this.inventory
      .watchUnits()
      .pipe(catchError(() => of<readonly UnitOfMeasureOption[]>([]))),
    { initialValue: [] },
  );

  /* --- Movement Ledger State --- */
  private readonly pageState = toSignal(
    toObservable(
      computed(() => ({
        filters: this.state.filters(),
        sort: this.state.sort(),
        pageIndex: this.state.pageIndex(),
        pageSize: this.state.pageSize(),
      })),
    ).pipe(
      switchMap(({ filters, sort, pageIndex, pageSize }) =>
        this.inventory.watchPage(filters, sort, { pageIndex, pageSize }).pipe(
          map((page): PageState => ({ page, loading: false, error: "" })),
          startWith<PageState>({ page: EMPTY_PAGE, loading: true, error: "" }),
          catchError((err: unknown) =>
            of<PageState>({
              page: EMPTY_PAGE,
              loading: false,
              error:
                err instanceof Error
                  ? err.message
                  : "Could not load inventory movements.",
            }),
          ),
        ),
      ),
    ),
    { initialValue: { page: EMPTY_PAGE, loading: true, error: "" } },
  );

  protected readonly summary = toSignal(
    toObservable(this.state.filters).pipe(
      switchMap((filters) =>
        this.inventory
          .watchSummary(filters)
          .pipe(catchError(() => of(EMPTY_INVENTORY_SUMMARY))),
      ),
    ),
    { initialValue: EMPTY_INVENTORY_SUMMARY },
  );

  protected readonly items = computed(() => this.pageState()?.page.items ?? []);
  protected readonly total = computed(() => this.pageState()?.page.total ?? 0);
  protected readonly loading = computed(
    () => this.pageState()?.loading ?? false,
  );
  protected readonly error = computed(() => this.pageState()?.error ?? "");

  /* --- Stocktake & Write-Offs Audit State --- */
  protected readonly auditFilters = signal<StockAdjustmentFilters>(
    DEFAULT_STOCK_ADJUSTMENT_FILTERS,
  );
  protected readonly auditPageIndex = signal<number>(0);
  protected readonly auditPageSize = signal<number>(20);

  private readonly auditPageState = toSignal(
    toObservable(
      computed(() => ({
        filters: this.auditFilters(),
        pageIndex: this.auditPageIndex(),
        pageSize: this.auditPageSize(),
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
        items: [] as readonly StockAdjustmentAuditItem[],
        total: 0,
        loading: true,
        error: "",
      },
    },
  );

  protected readonly auditSummary = toSignal(
    toObservable(this.auditFilters).pipe(
      switchMap((filters) =>
        this.inventory
          .watchAuditSummary(filters)
          .pipe(catchError(() => of(EMPTY_STOCK_ADJUSTMENT_SUMMARY))),
      ),
    ),
    { initialValue: EMPTY_STOCK_ADJUSTMENT_SUMMARY },
  );

  protected readonly auditItems = computed(
    () => this.auditPageState()?.items ?? [],
  );
  protected readonly auditTotal = computed(
    () => this.auditPageState()?.total ?? 0,
  );
  protected readonly auditLoading = computed(
    () => this.auditPageState()?.loading ?? false,
  );
  protected readonly auditError = computed(
    () => this.auditPageState()?.error ?? "",
  );

  ngOnInit(): void {
    const queryMap = this.route.snapshot?.queryParamMap;
    if (queryMap) {
      const routeView = queryMap.get("view");
      if (routeView === "audit" || routeView === "ledger") {
        this.activeView.set(routeView);
      }
      const routeProductId = queryMap.get("productId");
      if (routeProductId) {
        this.state.filters.update((f) => ({ ...f, productId: routeProductId }));
        this.auditFilters.update((f) => ({ ...f, productId: routeProductId }));
      }
    }

    if (this.route.queryParamMap) {
      this.route.queryParamMap.subscribe((params) => {
        const v = params.get("view");
        if (v === "audit" || v === "ledger") {
          this.activeView.set(v);
        }
        const pid = params.get("productId");
        if (pid) {
          this.state.filters.update((f) => ({ ...f, productId: pid }));
          this.auditFilters.update((f) => ({ ...f, productId: pid }));
        }
      });
    }
  }

  isOwner(): boolean {
    return this.auth.user()?.role === "OWNER";
  }

  setView(view: InventoryViewMode): void {
    this.activeView.set(view);
    if (this.router) {
      void this.router.navigate([], {
        relativeTo: this.route,
        queryParams: { view },
        queryParamsHandling: "merge",
      });
    }
  }

  /* --- Ledger Handlers --- */
  onFiltersChange(filters: InventoryFilters): void {
    this.state.filters.set(filters);
    this.state.pageIndex.set(0);
  }

  onSortChange(sort: InventorySort): void {
    this.state.sort.set(sort);
  }

  onPage(event: PageEvent): void {
    this.state.pageIndex.set(event.pageIndex);
    this.state.pageSize.set(event.pageSize);
  }

  /* --- Audit Handlers --- */
  onAuditSearchChange(search: string): void {
    this.auditFilters.update((f) => ({ ...f, search }));
    this.auditPageIndex.set(0);
  }

  onAuditDirectionChange(direction: "ALL" | "IN" | "OUT"): void {
    this.auditFilters.update((f) => ({ ...f, direction }));
    this.auditPageIndex.set(0);
  }

  onAuditPresetChange(datePreset: DatePreset): void {
    this.auditFilters.update((f) => ({ ...f, datePreset }));
    this.auditPageIndex.set(0);
  }

  onAuditCustomFromChange(customFrom: string): void {
    this.auditFilters.update((f) => ({ ...f, customFrom }));
    this.auditPageIndex.set(0);
  }

  onAuditCustomToChange(customTo: string): void {
    this.auditFilters.update((f) => ({ ...f, customTo }));
    this.auditPageIndex.set(0);
  }

  onAuditProductChange(productId: string): void {
    this.auditFilters.update((f) => ({ ...f, productId }));
    this.auditPageIndex.set(0);
  }

  onAuditReasonChange(reason: StockMovementReason | "ALL"): void {
    this.auditFilters.update((f) => ({ ...f, reason }));
    this.auditPageIndex.set(0);
  }

  resetAuditFilters(): void {
    this.auditFilters.set(DEFAULT_STOCK_ADJUSTMENT_FILTERS);
    this.auditPageIndex.set(0);
  }

  onAuditPage(event: PageEvent): void {
    this.auditPageIndex.set(event.pageIndex);
    this.auditPageSize.set(event.pageSize);
  }

  /* --- Dialogs & Operations --- */
  openDetail(movement: StockMovementItem): void {
    this.dialog.open(StockMovementDetailDialogComponent, {
      data: movement,
      width: "680px",
      maxWidth: "92vw",
    });
  }

  async openNewAdjustment(): Promise<void> {
    const preselected =
      this.activeView() === "ledger"
        ? this.state.filters().productId
        : this.auditFilters().productId;

    const ref = this.dialog.open(InventoryAdjustmentDialogComponent, {
      data: {
        products: this.products(),
        preselectedProductId: preselected || undefined,
      },
      width: "720px",
      maxWidth: "92vw",
    });

    const adjustment = await firstValueFrom(ref.afterClosed());
    if (!adjustment) return;
    try {
      await this.inventory.recordAdjustment(adjustment);
      this.successMessage.set("Stock adjustment recorded successfully.");
      setTimeout(() => this.successMessage.set(""), 4000);
    } catch (err: unknown) {
      this.errorMessage.set(
        err instanceof Error ? err.message : "Failed to record adjustment.",
      );
      setTimeout(() => this.errorMessage.set(""), 5000);
    }
  }

  exportCsv(): void {
    this.exportCsvClient();
  }

  exportCsvClient(): void {
    if (this.activeView() === "ledger") {
      void this.inventory.exportCsv(
        this.items(),
        this.summary(),
        this.state.filters(),
      );
    } else {
      void this.inventory.exportAuditCsv(
        this.auditItems(),
        this.auditSummary(),
      );
    }
  }

  exportCsvServer(): void {
    const f = this.state.filters();
    const dates = resolveInventoryReportDates(
      f.datePreset,
      f.customFrom,
      f.customTo,
    );
    this.isExporting.set(true);
    const filename = `inventory-report-${dates.fromDateStr}_to_${dates.toDateStr}.csv`;
    this.apiService
      .downloadInventoryReport(dates.fromDateStr, dates.toDateStr, "CSV", f)
      .subscribe({
        next: (blob) => {
          this.isExporting.set(false);
          void this.fileExport.saveAndNotify({
            fileName: filename,
            data: blob,
          });
        },
        error: () => {
          this.isExporting.set(false);
          this.exportCsvClient();
        },
      });
  }

  exportPdfServer(): void {
    const f = this.state.filters();
    const dates = resolveInventoryReportDates(
      f.datePreset,
      f.customFrom,
      f.customTo,
    );
    this.isExporting.set(true);
    const filename = `inventory-report-${dates.fromDateStr}_to_${dates.toDateStr}.pdf`;
    this.apiService
      .downloadInventoryReport(dates.fromDateStr, dates.toDateStr, "PDF", f)
      .subscribe({
        next: (blob) => {
          this.isExporting.set(false);
          void this.fileExport.saveAndNotify({
            fileName: filename,
            data: blob,
          });
        },
        error: () => {
          this.isExporting.set(false);
        },
      });
  }

  printReport(): void {
    if (this.activeView() === "ledger") {
      this.inventory.printReport(this.items(), this.summary());
    } else {
      void this.inventory.printAuditReport(
        this.auditItems(),
        this.auditSummary(),
      );
    }
  }
}
