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
import { MatIconModule } from "@angular/material/icon";
import { MatMenuModule } from "@angular/material/menu";
import { MatProgressSpinnerModule } from "@angular/material/progress-spinner";
import { MatTooltipModule } from "@angular/material/tooltip";
import { KeyValuePipe } from "@angular/common";
import { catchError, of, switchMap } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { TaxReportsRepository } from "../../data/tax-reports.repository";
import { buildAnnexureACsv } from "../../domain/tax-reports-calculator";
import { AnnexureAReportData } from "../../models/tax-reports.model";
import { TaxReportsApiService } from "../../services/tax-reports-api.service";

const EMPTY_ANNEXURE_A: AnnexureAReportData = {
  taxPeriod: "",
  storeName: "",
  storeNtn: "",
  storeStrn: "",
  rows: [],
  summary: {
    totalPurchaseValue: "0.00",
    totalInputTaxPaid: "0.00",
    totalAdmissibleInputTax: "0.00",
    totalInadmissibleInputTax: "0.00",
    inadmissibleByReason: {},
  },
};

@Component({
  selector: "app-annexure-a-page",
  imports: [
    FormsModule,
    KeyValuePipe,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatProgressSpinnerModule,
    MatTooltipModule,
  ],
  templateUrl: "./annexure-a.page.html",
  host: { class: "block max-w-[1400px] mx-auto px-6 pt-4 pb-12" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AnnexureAPage {
  private readonly auth = inject(AuthService);
  private readonly onlineService = inject(OnlineService);
  private readonly repository = inject(TaxReportsRepository);
  private readonly apiService = inject(TaxReportsApiService);
  private readonly fileExport = inject(FileExportService);

  protected readonly isOnline = this.onlineService.online;
  protected readonly selectedPeriod = signal<string>(
    new Date().toISOString().slice(0, 7),
  );
  protected readonly isExporting = signal<boolean>(false);
  protected readonly errorMessage = signal<string | null>(null);

  private readonly storeId = computed(() => this.auth.user()?.storeId ?? "");

  private readonly queryParams = computed(() => ({
    storeId: this.storeId(),
    period: this.selectedPeriod(),
  }));

  protected readonly reportData = toSignal(
    toObservable(this.queryParams).pipe(
      switchMap(({ storeId, period }) => {
        if (!storeId || !period) {
          return of(EMPTY_ANNEXURE_A);
        }
        return this.repository.watchAnnexureA(storeId, period).pipe(
          catchError((err) => {
            this.errorMessage.set(
              err instanceof Error
                ? err.message
                : "Failed to load Annexure A data",
            );
            return of(EMPTY_ANNEXURE_A);
          }),
        );
      }),
    ),
    { initialValue: EMPTY_ANNEXURE_A },
  );

  protected onPeriodChange(event: Event): void {
    const target = event.target as HTMLInputElement;
    if (target.value && /^\d{4}-\d{2}$/.test(target.value)) {
      this.selectedPeriod.set(target.value);
    }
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
    const data = this.reportData();
    const period = this.selectedPeriod();
    const filename = `annexure-a-${period}.csv`;
    const csv = buildAnnexureACsv(data);
    void this.fileExport.saveAndNotify({
      fileName: filename,
      data: csv,
    });
  }

  protected exportCsvServer(): void {
    const period = this.selectedPeriod();
    if (!this.isOnline()) {
      this.exportCsvClient();
      return;
    }

    this.isExporting.set(true);
    const filename = `annexure-a-${period}.csv`;
    this.apiService.downloadAnnexureA(period, "CSV").subscribe({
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
    if (!this.isOnline()) return;

    this.isExporting.set(true);
    const filename = `annexure-a-${period}.pdf`;
    this.apiService.downloadAnnexureA(period, "PDF").subscribe({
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

