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
import { catchError, of, switchMap } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { TaxReportsRepository } from "../../data/tax-reports.repository";
import { buildAnnexureCCsv } from "../../domain/tax-reports-calculator";
import {
  AnnexureCReportData,
} from "../../models/tax-reports.model";
import { TaxReportsApiService } from "../../services/tax-reports-api.service";

const EMPTY_ANNEXURE_C: AnnexureCReportData = {
  taxPeriod: "",
  storeName: "",
  storeNtn: "",
  storeStrn: "",
  rows: [],
  summary: {
    totalRegisteredTaxableValue: "0.00",
    totalRegisteredSalesTax: "0.00",
    totalUnregisteredTaxableValue: "0.00",
    totalUnregisteredSalesTax: "0.00",
    totalUnregisteredFurtherTax: "0.00",
    totalThirdScheduleTaxableValue: "0.00",
    totalThirdScheduleSalesTax: "0.00",
    totalExemptZeroRatedTaxableValue: "0.00",
    totalOutputSalesTaxPayable: "0.00",
    totalFurtherTaxPayable: "0.00",
  },
};

@Component({
  selector: "app-annexure-c-page",
  imports: [
    FormsModule,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatProgressSpinnerModule,
    MatTooltipModule,
  ],
  templateUrl: "./annexure-c.page.html",
  host: { class: "block max-w-[1400px] mx-auto px-6 pt-4 pb-12" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AnnexureCPage {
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
          return of(EMPTY_ANNEXURE_C);
        }
        return this.repository.watchAnnexureC(storeId, period).pipe(
          catchError((err) => {
            this.errorMessage.set(
              err instanceof Error ? err.message : "Failed to load Annexure C data",
            );
            return of(EMPTY_ANNEXURE_C);
          }),
        );
      }),
    ),
    { initialValue: EMPTY_ANNEXURE_C },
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
    const filename = `annexure-c-${period}.csv`;
    const csv = buildAnnexureCCsv(data);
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
    const filename = `annexure-c-${period}.csv`;
    this.apiService.downloadAnnexureC(period, "CSV").subscribe({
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
    const filename = `annexure-c-${period}.pdf`;
    this.apiService.downloadAnnexureC(period, "PDF").subscribe({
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

