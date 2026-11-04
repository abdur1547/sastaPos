import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  output,
} from "@angular/core";
import { toObservable, toSignal } from "@angular/core/rxjs-interop";
import { FormControl, FormGroup, ReactiveFormsModule } from "@angular/forms";
import { provideNativeDateAdapter } from "@angular/material/core";
import { MatDatepickerModule } from "@angular/material/datepicker";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatSelectModule } from "@angular/material/select";
import { of, startWith, switchMap } from "rxjs";

import {
  DatePreset,
  LEDGER_DATE_PRESET_LABELS,
} from "../../models/ledger.model";

@Component({
  selector: "app-date-preset-filters",
  imports: [
    ReactiveFormsModule,
    MatDatepickerModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
  ],
  providers: [provideNativeDateAdapter()],
  template: `
    <mat-form-field
      appearance="outline"
      class="period-field w-[180px]"
      subscriptSizing="dynamic"
    >
      <mat-label>Period</mat-label>
      <mat-icon matPrefix>calendar_month</mat-icon>
      @if (datePresetControl(); as control) {
        <mat-select [formControl]="control">
          @for (preset of presets; track preset[0]) {
            <mat-option [value]="preset[0]">{{ preset[1] }}</mat-option>
          }
        </mat-select>
      } @else {
        <mat-select
          [value]="datePreset()"
          (selectionChange)="onPresetChange($event.value)"
        >
          @for (preset of presets; track preset[0]) {
            <mat-option [value]="preset[0]">{{ preset[1] }}</mat-option>
          }
        </mat-select>
      }
    </mat-form-field>

    @if (isCustom()) {
      <mat-form-field
        appearance="outline"
        class="range-field w-[240px]"
        subscriptSizing="dynamic"
      >
        <mat-label>From – To</mat-label>
        <mat-date-range-input
          [formGroup]="rangeGroup()"
          [rangePicker]="rangePicker"
        >
          <input matStartDate formControlName="start" placeholder="From" />
          <input matEndDate formControlName="end" placeholder="To" />
        </mat-date-range-input>
        <mat-datepicker-toggle matIconSuffix [for]="rangePicker" />
        <mat-date-range-picker #rangePicker />
      </mat-form-field>
    }
  `,
  host: { class: "inline-flex items-center gap-3 flex-wrap" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DatePresetFiltersComponent {
  readonly datePreset = input<DatePreset>("all");
  readonly customFrom = input<string>("");
  readonly customTo = input<string>("");

  readonly datePresetControl = input<FormControl<
    DatePreset | string | null
  > | null>(null);
  readonly customRangeGroup = input<FormGroup<{
    start: FormControl<Date | null>;
    end: FormControl<Date | null>;
  }> | null>(null);

  readonly datePresetChange = output<DatePreset>();
  readonly rangeChange = output<{ customFrom: string; customTo: string }>();

  protected readonly presets = Object.entries(LEDGER_DATE_PRESET_LABELS) as [
    DatePreset,
    string,
  ][];

  protected readonly defaultRange = new FormGroup({
    start: new FormControl<Date | null>(null),
    end: new FormControl<Date | null>(null),
  });

  protected readonly rangeGroup = computed(
    () => this.customRangeGroup() ?? this.defaultRange,
  );

  private readonly controlValue = toSignal(
    toObservable(this.datePresetControl).pipe(
      switchMap((ctrl) =>
        ctrl ? ctrl.valueChanges.pipe(startWith(ctrl.value)) : of(null),
      ),
    ),
    { initialValue: this.datePresetControl()?.value ?? null },
  );

  protected readonly isCustom = computed(() => {
    const ctrl = this.datePresetControl();
    if (ctrl) {
      return this.controlValue() === "custom";
    }
    return this.datePreset() === "custom";
  });

  protected readonly customStartDate = computed(() => {
    const from = this.customFrom();
    return from ? new Date(`${from}T00:00:00`) : null;
  });

  protected readonly customEndDate = computed(() => {
    const to = this.customTo();
    return to ? new Date(`${to}T00:00:00`) : null;
  });

  protected onPresetChange(preset: DatePreset): void {
    this.datePresetChange.emit(preset);
  }

  protected onStartDateChange(date: Date | null): void {
    const fromStr = date ? toDateText(date) : "";
    this.rangeChange.emit({ customFrom: fromStr, customTo: this.customTo() });
  }

  protected onEndDateChange(date: Date | null): void {
    const toStr = date ? toDateText(date) : "";
    this.rangeChange.emit({ customFrom: this.customFrom(), customTo: toStr });
  }
}

function toDateText(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${date.getFullYear()}-${month}-${day}`;
}
