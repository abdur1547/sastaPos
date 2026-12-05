import {
  ChangeDetectionStrategy,
  ChangeDetectorRef,
  Component,
  DestroyRef,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from "@angular/core";
import {
  takeUntilDestroyed,
  toObservable,
  toSignal,
} from "@angular/core/rxjs-interop";
import { FormControl, ReactiveFormsModule } from "@angular/forms";
import {
  MatAutocompleteModule,
  MatAutocompleteSelectedEvent,
  MatAutocompleteTrigger,
} from "@angular/material/autocomplete";
import { MatChipsModule } from "@angular/material/chips";
import { ErrorStateMatcher } from "@angular/material/core";
import {
  MatFormFieldModule,
  SubscriptSizing,
} from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { startWith, switchMap } from "rxjs";

import { SearchSelectOption } from "./search-select.model";

/**
 * Multi-value sibling of `app-search-select`: the same outlined type-to-search
 * input, with each chosen option shown as a removable chip. The bound `control`
 * holds the chosen options' `value`s in the order they were picked.
 */
@Component({
  selector: "app-search-multi-select",
  imports: [
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
  ],
  templateUrl: "./search-multi-select.component.html",
  host: { class: "block" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SearchMultiSelectComponent {
  readonly control = input.required<FormControl<string[]>>();
  readonly label = input.required<string>();
  readonly options = input<readonly SearchSelectOption[]>([]);
  readonly searchPlaceholder = input("Search...");
  readonly icon = input("");
  readonly errorMessage = input("");
  readonly subscriptSizing = input<SubscriptSizing>("fixed");

  private readonly trigger = viewChild.required(MatAutocompleteTrigger);

  /** Text typed in the search box; never part of the value. */
  protected readonly text = new FormControl("", { nonNullable: true });
  private readonly typed = toSignal(this.text.valueChanges, {
    initialValue: "",
  });
  private readonly value = signal<readonly string[]>([]);
  protected readonly disabled = signal(false);

  /** Chosen options, in the control's order; unknown values are skipped. */
  protected readonly selected = computed(() => {
    const byValue = new Map(
      this.options().map((option) => [option.value, option]),
    );
    return this.value()
      .map((value) => byValue.get(value))
      .filter((option): option is SearchSelectOption => !!option);
  });

  /** Unchosen options matching every typed word. */
  protected readonly filtered = computed(() => {
    const chosen = new Set(this.value());
    const terms = normalize(this.typed()).split(" ").filter(Boolean);
    return this.options().filter((option) => {
      if (chosen.has(option.value)) return false;
      const label = normalize(option.label);
      return terms.every((term) => label.includes(term));
    });
  });

  protected readonly placeholder = computed(() =>
    this.selected().length ? "" : this.searchPlaceholder(),
  );

  protected readonly errorMatcher: ErrorStateMatcher = {
    isErrorState: () => {
      const control = this.control();
      return control.invalid && (control.touched || control.dirty);
    },
  };

  constructor() {
    const destroyRef = inject(DestroyRef);
    const changeDetector = inject(ChangeDetectorRef);
    // Follow the bound control: form resets, products loaded for editing, disabling.
    toObservable(this.control)
      .pipe(
        switchMap((control) => control.events.pipe(startWith(null))),
        takeUntilDestroyed(destroyRef),
      )
      .subscribe(() => {
        const control = this.control();
        this.value.set([...(control.value ?? [])]);
        this.disabled.set(control.disabled);
        if (control.disabled !== this.text.disabled) {
          if (control.disabled) this.text.disable({ emitEvent: false });
          else this.text.enable({ emitEvent: false });
        }
        changeDetector.markForCheck();
      });
  }

  protected onSelected(
    event: MatAutocompleteSelectedEvent,
    field: HTMLInputElement,
  ): void {
    const value = event.option.value as string;
    const control = this.control();
    if (!control.value.includes(value)) {
      control.setValue([...control.value, value]);
      control.markAsDirty();
    }
    control.markAsTouched();
    this.clearText(field);
    // Stay open so several options can be picked in a row.
    queueMicrotask(() => this.trigger().openPanel());
  }

  protected remove(value: string): void {
    const control = this.control();
    if (control.disabled) return;
    control.setValue(control.value.filter((item) => item !== value));
    control.markAsDirty();
    control.markAsTouched();
  }

  protected onBlur(field: HTMLInputElement): void {
    // With the list open, blur may be a click on an option: `closed` handles it.
    if (this.trigger().panelOpen) return;
    this.onClosed(field);
  }

  protected onClosed(field: HTMLInputElement): void {
    // Typed text that was not picked from the list is discarded.
    this.control().markAsTouched();
    this.clearText(field);
  }

  private clearText(field: HTMLInputElement): void {
    field.value = "";
    this.text.setValue("");
  }
}

function normalize(value: string): string {
  return value.toLocaleLowerCase().replace(/\s+/g, " ").trim();
}
