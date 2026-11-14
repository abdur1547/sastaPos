import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
} from "@angular/core";
import { toObservable, toSignal } from "@angular/core/rxjs-interop";
import { ActivatedRoute, RouterLink } from "@angular/router";
import { FormsModule } from "@angular/forms";
import { MatButtonModule } from "@angular/material/button";
import { MatButtonToggleModule } from "@angular/material/button-toggle";
import { MatIconModule } from "@angular/material/icon";
import { MatMenuModule } from "@angular/material/menu";
import { MatTooltipModule } from "@angular/material/tooltip";
import { DatePipe } from "@angular/common";
import { catchError, defer, map, of, startWith, switchMap } from "rxjs";

import { FileExportService } from "../../../../core/export/file-export.service";
import { OnlineService } from "../../../../core/network/online.service";
import { CustomerService } from "../../customer.service";
import {
  CustomerStatementData,
  EMPTY_STATEMENT_DATA,
  buildClientCustomerStatementCsv,
} from "../../customer-statement.model";
import { CustomerStatementApiService } from "../../customer-statement-api.service";
import {
  LedgerDatePreset,
  LEDGER_DATE_PRESET_LABELS,
} from "../../customer-ledger.model";
import { watchCustomerPage } from "../customer-page-state";

interface StatementState {
  readonly data: CustomerStatementData;
  readonly loading: boolean;
  readonly error: string;
}

@Component({
  selector: "app-customer-statement-page",
  imports: [
    RouterLink,
    FormsModule,
    DatePipe,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatMenuModule,
    MatTooltipModule,
  ],
  templateUrl: "./customer-statement.page.html",
  host: { class: "block max-w-[1200px] mx-auto px-6 pt-4 pb-12 print:p-0 print:max-w-full" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CustomerStatementPage {
  private readonly route = inject(ActivatedRoute);
  private readonly customers = inject(CustomerService);
  private readonly onlineService = inject(OnlineService);
  private readonly apiService = inject(CustomerStatementApiService);
  private readonly fileExport = inject(FileExportService);

  protected readonly isOnline = this.onlineService.online;
  protected readonly isExporting = signal(false);

  protected readonly customerState = toSignal(
    watchCustomerPage(this.route, this.customers),
  );

  protected readonly customerId = toSignal(
    this.route.paramMap.pipe(map((params) => params.get("id") ?? "")),
    { initialValue: "" },
  );

  protected readonly datePreset = signal<LedgerDatePreset>("all");
  protected readonly customFrom = signal<string>("");
  protected readonly customTo = signal<string>("");

  private readonly statementState = toSignal(
    toObservable(
      computed(() => ({
        id: this.customerId(),
        preset: this.datePreset(),
        from: this.customFrom(),
        to: this.customTo(),
      })),
    ).pipe(
      switchMap(({ id, preset, from, to }) => {
        if (!id) {
          return of<StatementState>({
            data: EMPTY_STATEMENT_DATA,
            loading: false,
            error: "",
          });
        }
        return defer(() => this.customers.watchStatement(id, preset, from, to)).pipe(
          map((data): StatementState => ({ data, loading: false, error: "" })),
          startWith<StatementState>({
            data: EMPTY_STATEMENT_DATA,
            loading: true,
            error: "",
          }),
          catchError((err: unknown) =>
            of<StatementState>({
              data: EMPTY_STATEMENT_DATA,
              loading: false,
              error:
                err instanceof Error
                  ? err.message
                  : "Could not load customer statement.",
            }),
          ),
        );
      }),
    ),
    {
      initialValue: {
        data: EMPTY_STATEMENT_DATA,
        loading: true,
        error: "",
      },
    },
  );

  protected readonly statement = computed(() => this.statementState().data);
  protected readonly summary = computed(() => this.statement().summary);
  protected readonly entries = computed(() => this.statement().entries);
  protected readonly loading = computed(() => this.statementState().loading);
  protected readonly error = computed(() => this.statementState().error);

  protected setPreset(preset: LedgerDatePreset): void {
    this.datePreset.set(preset);
  }

  protected updateCustomFrom(val: string): void {
    this.customFrom.set(val);
  }

  protected updateCustomTo(val: string): void {
    this.customTo.set(val);
  }

  // --- Exporting ---

  protected exportCsvClient(): void {
    const cState = this.customerState();
    const cust = cState?.status === "ready" ? cState.customer : null;
    const name = cust ? cust.name : "Customer";
    const phone = cust?.phoneNumber;
    const ntn = cust?.ntn;
    const presetLabel = LEDGER_DATE_PRESET_LABELS[this.datePreset()] ?? this.datePreset();
    const period = this.datePreset() === "custom"
      ? `${this.customFrom()} to ${this.customTo()}`
      : presetLabel;

    const csv = buildClientCustomerStatementCsv(
      this.statement(),
      name,
      phone,
      ntn,
      period,
    );
    void this.fileExport.saveAndNotify({
      fileName: `customer-statement-${this.customerId()}.csv`,
      data: csv,
    });
  }

  protected exportCsvServer(): void {
    const id = this.customerId();
    if (!id) return;
    this.isExporting.set(true);
    const from = this.customFrom() || undefined;
    const to = this.customTo() || undefined;

    this.apiService.downloadStatement(id, "CSV", from, to).subscribe({
      next: (blob) => {
        this.isExporting.set(false);
        void this.fileExport.saveAndNotify({
          fileName: `customer-statement-${id}.csv`,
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
    const id = this.customerId();
    if (!id) return;
    this.isExporting.set(true);
    const from = this.customFrom() || undefined;
    const to = this.customTo() || undefined;

    this.apiService.downloadStatement(id, "PDF", from, to).subscribe({
      next: (blob) => {
        this.isExporting.set(false);
        void this.fileExport.saveAndNotify({
          fileName: `customer-statement-${id}.pdf`,
          data: blob,
        });
      },
      error: () => {
        this.isExporting.set(false);
      },
    });
  }
}
