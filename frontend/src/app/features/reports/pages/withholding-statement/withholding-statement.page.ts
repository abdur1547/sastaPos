import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
} from "@angular/core";
import { toObservable, toSignal } from "@angular/core/rxjs-interop";
import { FormsModule } from "@angular/forms";
import { MatButtonModule } from "@angular/material/button";
import { MatButtonToggleModule } from "@angular/material/button-toggle";
import { MatIconModule } from "@angular/material/icon";
import { MatMenuModule } from "@angular/material/menu";
import { MatProgressSpinnerModule } from "@angular/material/progress-spinner";
import { MatTooltipModule } from "@angular/material/tooltip";
import { catchError, of, switchMap } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { TaxReportsRepository } from "../../data/tax-reports.repository";
import { buildWithholdingStatementCsv } from "../../domain/tax-reports-calculator";
import {
  WithholdingStatementData,
  WithholdingTypeFilter,
} from "../../models/tax-reports.model";
import { TaxReportsApiService } from "../../services/tax-reports-api.service";

const EMPTY_WITHHOLDING: WithholdingStatementData = {
  taxPeriod: "",
  statementType: "ALL",
  storeName: "",
  storeNtn: "",
  storeStrn: "",
  rows: [],
  summary: {
    totalEntries: 0,
    totalTaxableBase: "0.00",
    totalSalesTaxWithheld: "0.00",
    totalIncomeTaxWithheld: "0.00",
    grandTotalWithheld: "0.00",
  },
};

@Component({
  selector: "app-withholding-statement-page",
  imports: [
    FormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatMenuModule,
    MatProgressSpinnerModule,
    MatTooltipModule,
  ],
  templateUrl: "./withholding-statement.page.html",
  host: { class: "block max-w-[1400px] mx-auto px-6 pt-4 pb-12" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WithholdingStatementPage {
  private readonly auth = inject(AuthService);
  private readonly onlineService = inject(OnlineService);
  private readonly repository = inject(TaxReportsRepository);
  private readonly apiService = inject(TaxReportsApiService);
  private readonly fileExport = inject(FileExportService);

  protected readonly isOnline = this.onlineService.online;
  protected readonly selectedPeriod = signal<string>(
    new Date().toISOString().slice(0, 7),
  );
  protected readonly selectedType = signal<WithholdingTypeFilter>("ALL");
  protected readonly isExporting = signal<boolean>(false);
  protected readonly errorMessage = signal<string | null>(null);

  private readonly storeId = computed(() => this.auth.user()?.storeId ?? "");

  private readonly queryParams = computed(() => ({
    storeId: this.storeId(),
    period: this.selectedPeriod(),
    type: this.selectedType(),
  }));

  protected readonly statementData = toSignal(
    toObservable(this.queryParams).pipe(
      switchMap(({ storeId, period, type }) => {
        if (!storeId || !period) {
          return of(EMPTY_WITHHOLDING);
        }
        return this.repository
          .watchWithholdingStatement(storeId, period, type)
          .pipe(
            catchError((err) => {
              this.errorMessage.set(
                err instanceof Error
                  ? err.message
                  : "Failed to load withholding statement",
              );
              return of(EMPTY_WITHHOLDING);
            }),
          );
      }),
    ),
    { initialValue: EMPTY_WITHHOLDING },
  );

  protected onPeriodChange(event: Event): void {
    const target = event.target as HTMLInputElement;
    if (target.value && /^\d{4}-\d{2}$/.test(target.value)) {
      this.selectedPeriod.set(target.value);
    }
  }

  protected setTypeFilter(type: WithholdingTypeFilter): void {
    this.selectedType.set(type);
  }

  protected prevMonth(): void {
    const [y, m] = this.selectedPeriod().split("-").map(Number);
    const d = new Date(y, m - 2, 1);
    this.selectedPeriod.set(d.toISOString().slice(0, 7));
  }

  protected nextMonth(): void {
    const [y, m] = this.selectedPeriod().split("-").map(Number);
    const d = new Date(y, m, 1);
    this.selectedPeriod.set(d.toISOString().slice(0, 7));
  }

  protected exportCsvClient(): void {
    const data = this.statementData();
    const period = this.selectedPeriod();
    const filename = `withholding-statement-${period}.csv`;
    const csv = buildWithholdingStatementCsv(data);
    void this.fileExport.saveAndNotify({
      fileName: filename,
      data: csv,
    });
  }

  protected exportCsvServer(): void {
    const period = this.selectedPeriod();
    const type = this.selectedType();
    if (!this.isOnline()) {
      this.exportCsvClient();
      return;
    }

    this.isExporting.set(true);
    const filename = `withholding-statement-${period}.csv`;
    this.apiService
      .downloadWithholdingStatement(period, type, "CSV")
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
    const period = this.selectedPeriod();
    const type = this.selectedType();
    if (!this.isOnline()) return;

    this.isExporting.set(true);
    const filename = `withholding-statement-${period}.pdf`;
    this.apiService
      .downloadWithholdingStatement(period, type, "PDF")
      .subscribe({
        next: (blob) => {
          this.isExporting.set(false);
          void this.fileExport.saveAndNotify({
            fileName: filename,
            data: blob,
          });
        },
        error: (err) => {
          this.isExporting.set(false);
          this.errorMessage.set(
            err instanceof Error ? err.message : "PDF export failed.",
          );
        },
      });
  }
}

