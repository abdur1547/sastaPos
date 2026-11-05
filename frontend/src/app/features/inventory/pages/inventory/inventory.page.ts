import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from "@angular/core";
import { toObservable, toSignal } from "@angular/core/rxjs-interop";
import { ActivatedRoute, RouterLink } from "@angular/router";
import { MatButtonModule } from "@angular/material/button";
import { MatDialog } from "@angular/material/dialog";
import { MatIconModule } from "@angular/material/icon";
import { MatMenuModule } from "@angular/material/menu";
import { MatPaginatorModule, PageEvent } from "@angular/material/paginator";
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
  EMPTY_INVENTORY_SUMMARY,
  InventoryFilters,
  InventoryPage as InventoryPageModel,
  InventorySort,
  PAGE_SIZE_OPTIONS,
  ProductOption,
  StockMovementItem,
  UnitOfMeasureOption,
} from "../../models/inventory.model";
import { InventoryApiService } from "../../services/inventory-api.service";

interface PageState {
  readonly page: InventoryPageModel;
  readonly loading: boolean;
  readonly error: string;
}

const EMPTY_PAGE: InventoryPageModel = { items: [], total: 0 };

@Component({
  selector: "app-inventory-page",
  imports: [
    RouterLink,
    MatIconModule,
    MatButtonModule,
    MatMenuModule,
    MatPaginatorModule,
    MatTooltipModule,
    InventorySummaryStripComponent,
    InventoryFiltersComponent,
    InventoryTableComponent,
  ],
  templateUrl: "./inventory.page.html",
  host: { class: "flex flex-col gap-4 w-full max-w-full min-w-0 box-border" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly dialog = inject(MatDialog);
  private readonly inventory = inject(InventoryService);
  private readonly apiService = inject(InventoryApiService);
  private readonly fileExport = inject(FileExportService);
  private readonly onlineService = inject(OnlineService);
  protected readonly auth = inject(AuthService);
  protected readonly state = inject(InventoryState);

  protected readonly isOnline = this.onlineService.online;
  protected readonly isExporting = signal(false);
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly successMessage = signal("");
  protected readonly errorMessage = signal("");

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

  ngOnInit(): void {
    const routeProductId = this.route.snapshot.queryParamMap.get("productId");
    if (routeProductId) {
      this.state.filters.update((f) => ({ ...f, productId: routeProductId }));
    }
  }

  isOwner(): boolean {
    return this.auth.user()?.role === "OWNER";
  }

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

  openDetail(movement: StockMovementItem): void {
    this.dialog.open(StockMovementDetailDialogComponent, {
      data: movement,
      width: "680px",
      maxWidth: "92vw",
    });
  }

  async openNewAdjustment(): Promise<void> {
    const ref = this.dialog.open(InventoryAdjustmentDialogComponent, {
      data: {
        products: this.products(),
        preselectedProductId: this.state.filters().productId || undefined,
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
    void this.inventory.exportCsv(
      this.items(),
      this.summary(),
      this.state.filters(),
    );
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
    this.inventory.printReport(this.items(), this.summary());
  }
}
