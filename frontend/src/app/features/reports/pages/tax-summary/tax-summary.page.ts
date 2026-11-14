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
import { MatProgressSpinnerModule } from "@angular/material/progress-spinner";
import { MatTooltipModule } from "@angular/material/tooltip";
import { catchError, of, switchMap } from "rxjs";

import { AuthService } from "../../../../core/auth/auth.service";
import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { TaxReportsRepository } from "../../data/tax-reports.repository";
import { TaxSummaryData } from "../../models/tax-reports.model";
import { TaxReportsApiService } from "../../services/tax-reports-api.service";

const EMPTY_TAX_SUMMARY: TaxSummaryData = {
  taxPeriod: "",
  storeStrn: "",
  taxpayerCategory: "INDIVIDUAL",
  totalOutputTax: "0.00",
  totalEligibleInputTax: "0.00",
  section8bCapPercentage: "90.00",
  maxAllowableInputTax: "0.00",
  inputTaxCarriedForward: "0.00",
  netSalesTaxPayable: "0.00",
  furtherTaxPayable: "0.00",
  salesTaxWithheldByBuyers: "0.00",
  netPayableToFBR: "0.00",
};

@Component({
  selector: "app-tax-summary-page",
  imports: [
    FormsModule,
    MatButtonModule,
    MatIconModule,
    MatProgressSpinnerModule,
    MatTooltipModule,
  ],
  templateUrl: "./tax-summary.page.html",
  host: { class: "block max-w-[1400px] mx-auto px-6 pt-4 pb-12 print:p-0 print:max-w-full print:bg-white" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TaxSummaryPage {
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

  protected readonly summaryData = toSignal(
    toObservable(this.queryParams).pipe(
      switchMap(({ storeId, period }) => {
        if (!storeId || !period) {
          return of(EMPTY_TAX_SUMMARY);
        }
        return this.repository.watchTaxSummary(storeId, period).pipe(
          catchError((err) => {
            this.errorMessage.set(
              err instanceof Error
                ? err.message
                : "Failed to load tax return summary",
            );
            return of(EMPTY_TAX_SUMMARY);
          }),
        );
      }),
    ),
    { initialValue: EMPTY_TAX_SUMMARY },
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

  protected exportJson(): void {
    const data = this.summaryData();
    const period = this.selectedPeriod();
    const filename = `tax-summary-${period}.json`;
    const jsonString = JSON.stringify(data, null, 2);
    void this.fileExport.saveAndNotify({
      fileName: filename,
      data: new Blob([jsonString], { type: "application/json" }),
    });
  }

  protected printSummary(): void {
    if (typeof window !== "undefined") {
      window.print();
    }
  }
}

