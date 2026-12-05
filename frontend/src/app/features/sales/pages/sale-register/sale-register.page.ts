import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
} from "@angular/core";
import { toObservable, toSignal } from "@angular/core/rxjs-interop";
import { Router, RouterLink } from "@angular/router";
import { FormsModule, ReactiveFormsModule } from "@angular/forms";
import { MatButtonModule } from "@angular/material/button";
import { MatButtonToggleModule } from "@angular/material/button-toggle";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatMenuModule } from "@angular/material/menu";
import { MatProgressSpinnerModule } from "@angular/material/progress-spinner";
import { MatSelectModule } from "@angular/material/select";
import { MatTooltipModule } from "@angular/material/tooltip";
import { DatePipe } from "@angular/common";
import { catchError, map, of, startWith, switchMap } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import {
  CashierOption,
  DEFAULT_SALES_REPORT_FILTERS,
  EMPTY_SALES_REPORT_DATA,
  SalesReportData,
  SalesReportDatePreset,
  SalesReportFilters,
} from "../../../reports/models/sales-report.model";
import {
  buildClientSalesReportCsv,
  resolveReportDateRange,
} from "../../../reports/domain/sales-report-utils";
import { SalesReportRepository } from "../../../reports/data/sales-report.repository";
import { SalesReportApiService } from "../../../reports/services/sales-report-api.service";
import { FbrRegistrationService } from "../../../store/fbr-registration.service";

interface ReportState {
  readonly data: SalesReportData;
  readonly loading: boolean;
  readonly error: string;
}

@Component({
  selector: "app-sale-register-page",
  imports: [
    FormsModule,
    ReactiveFormsModule,
    RouterLink,
    DatePipe,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatProgressSpinnerModule,
    MatSelectModule,
    MatTooltipModule,
  ],
  templateUrl: "./sale-register.page.html",
  host: { class: "block max-w-[1400px] mx-auto px-6 pt-4 pb-12" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SaleRegisterPage {
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly onlineService = inject(OnlineService);
  private readonly repository = inject(SalesReportRepository);
  private readonly apiService = inject(SalesReportApiService);
  private readonly fileExport = inject(FileExportService);
  /** Tax collected is an FBR concept, shown only to FBR-registered stores. */
  protected readonly fbrRegistered = inject(FbrRegistrationService).registered;

  protected readonly isOnline = this.onlineService.online;
  protected readonly filters = signal<SalesReportFilters>(
    DEFAULT_SALES_REPORT_FILTERS,
  );
  protected readonly expandedRows = signal<Set<string>>(new Set());
  protected readonly isExporting = signal<boolean>(false);

  private readonly storeId = computed(() => this.auth.user()?.storeId ?? "");

  protected readonly cashiers = toSignal(
    toObservable(this.storeId).pipe(
      switchMap((storeId) =>
        storeId
          ? this.repository.watchCashiers(storeId)
          : of<readonly CashierOption[]>([]),
      ),
      catchError(() => of<readonly CashierOption[]>([])),
    ),
    { initialValue: [] },
  );

  protected readonly customers = toSignal(
    toObservable(this.storeId).pipe(
      switchMap((storeId) =>
        storeId
          ? this.repository.watchCustomers(storeId)
          : of<readonly { id: string; name: string }[]>([]),
      ),
      catchError(() => of<readonly { id: string; name: string }[]>([])),
    ),
    { initialValue: [] },
  );

  private readonly reportState = toSignal(
    toObservable(
      computed(() => ({
        storeId: this.storeId(),
        filters: this.filters(),
      })),
    ).pipe(
      switchMap(({ storeId, filters }) => {
        if (!storeId) {
          return of<ReportState>({
            data: EMPTY_SALES_REPORT_DATA,
            loading: false,
            error: "No store found",
          });
        }
        return this.repository.watchSalesReport(storeId, filters).pipe(
          map(
            (data): ReportState => ({
              data,
              loading: false,
              error: "",
            }),
          ),
          startWith<ReportState>({
            data: EMPTY_SALES_REPORT_DATA,
            loading: true,
            error: "",
          }),
          catchError((err: unknown) =>
            of<ReportState>({
              data: EMPTY_SALES_REPORT_DATA,
              loading: false,
              error:
                err instanceof Error
                  ? err.message
                  : "Failed to load sales register",
            }),
          ),
        );
      }),
    ),
    {
      initialValue: {
        data: EMPTY_SALES_REPORT_DATA,
        loading: true,
        error: "",
      },
    },
  );

  protected readonly data = computed(() => this.reportState().data);
  protected readonly summary = computed(() => this.data().summary);
  protected readonly sales = computed(() => this.data().sales);
  protected readonly refunds = computed(() => this.data().refunds);
  protected readonly loading = computed(() => this.reportState().loading);
  protected readonly error = computed(() => this.reportState().error);

  protected setPreset(preset: SalesReportDatePreset): void {
    this.filters.update((f) => ({ ...f, datePreset: preset }));
  }

  protected updateFilter<K extends keyof SalesReportFilters>(
    key: K,
    value: SalesReportFilters[K],
  ): void {
    this.filters.update((f) => ({ ...f, [key]: value }));
  }

  protected toggleRow(saleId: string): void {
    this.expandedRows.update((set) => {
      const next = new Set(set);
      if (next.has(saleId)) {
        next.delete(saleId);
      } else {
        next.add(saleId);
      }
      return next;
    });
  }

  protected isExpanded(saleId: string): boolean {
    return this.expandedRows().has(saleId);
  }

  protected toggleAllRows(): void {
    const allSales = this.sales();
    const current = this.expandedRows();
    if (current.size === allSales.length) {
      this.expandedRows.set(new Set());
    } else {
      this.expandedRows.set(new Set(allSales.map((s) => s.id)));
    }
  }

  protected allExpanded(): boolean {
    const all = this.sales();
    return all.length > 0 && this.expandedRows().size === all.length;
  }

  protected openSale(saleId: string, event?: Event): void {
    if (event) {
      event.stopPropagation();
    }
    void this.router.navigate(["/sales", saleId]);
  }

  // --- Export Actions ---

  protected exportCsvClient(): void {
    const f = this.filters();
    const range = resolveReportDateRange(f.datePreset, f.customFrom, f.customTo);
    const filename = `sales-report-${range.fromDateStr || "start"}_to_${range.toDateStr || "end"}.csv`;
    const csv = buildClientSalesReportCsv(this.data(), f, "Counter POS Store");
    void this.fileExport.saveAndNotify({
      fileName: filename,
      data: csv,
    });
  }

  protected exportCsvServer(): void {
    const f = this.filters();
    const range = resolveReportDateRange(f.datePreset, f.customFrom, f.customTo);
    if (!range.fromDateStr || !range.toDateStr) {
      this.exportCsvClient();
      return;
    }
    this.isExporting.set(true);
    const filename = `sales-report-${range.fromDateStr}_to_${range.toDateStr}.csv`;
    this.apiService
      .downloadSalesReport(range.fromDateStr, range.toDateStr, "CSV", f)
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

  protected exportPdfServer(): void {
    const f = this.filters();
    const range = resolveReportDateRange(f.datePreset, f.customFrom, f.customTo);
    if (!range.fromDateStr || !range.toDateStr) {
      return;
    }
    this.isExporting.set(true);
    const filename = `sales-report-${range.fromDateStr}_to_${range.toDateStr}.pdf`;
    this.apiService
      .downloadSalesReport(range.fromDateStr, range.toDateStr, "PDF", f)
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
}
