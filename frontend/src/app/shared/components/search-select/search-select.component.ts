import {
  ChangeDetectionStrategy,
  ChangeDetectorRef,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  signal,
  viewChild,
} from "@angular/core";
import { takeUntilDestroyed, toObservable } from "@angular/core/rxjs-interop";
import { FormControl, ReactiveFormsModule, Validators } from "@angular/forms";
import {
  MatAutocompleteModule,
  MatAutocompleteSelectedEvent,
  MatAutocompleteTrigger,
} from "@angular/material/autocomplete";
import { ErrorStateMatcher } from "@angular/material/core";
import {
  MatFormFieldModule,
  SubscriptSizing,
} from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { switchMap } from "rxjs";

import { SearchSelectOption } from "./search-select.model";

/**
 * Type-to-search picker in the same style as the Sell page product search: an
 * outlined text input with an autocomplete list. The bound `control` holds the
 * chosen option's `value`; the text in the box is only the search/display text.
 */
@Component({
  selector: "app-search-select",
  imports: [
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
  ],
  templateUrl: "./search-select.component.html",
  host: { class: "block" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SearchSelectComponent {
  readonly control = input.required<FormControl<string>>();
  readonly label = input.required<string>();
  readonly options = input<readonly SearchSelectOption[]>([]);
  /** When set, an empty value is a valid choice shown with this text (e.g. "All units"). */
  readonly emptyLabel = input<string>("");
  readonly searchPlaceholder = input("Search...");
  readonly icon = input("");
  readonly errorMessage = input("");
  readonly subscriptSizing = input<SubscriptSizing>("fixed");

  private readonly trigger = viewChild.required(MatAutocompleteTrigger);

  protected readonly requiredValidator = Validators.required;

  /** Text typed in (or shown in) the input box. */
  protected readonly text = new FormControl("", { nonNullable: true });
  private readonly typed = signal("");
  /** True while the user is filtering; the full list is shown otherwise. */
  private readonly searching = signal(false);

  protected readonly filtered = computed(() => {
    const terms = normalize(this.typed()).split(" ").filter(Boolean);
    if (!this.searching() || !terms.length) return this.options();
    return this.options().filter((option) => {
      const label = normalize(option.label);
      return terms.every((term) => label.includes(term));
    });
  });

  protected readonly placeholder = computed(
    () => this.emptyLabel() || this.searchPlaceholder(),
  );

  /** Errors follow the bound value control, not the search text. */
  protected readonly errorMatcher: ErrorStateMatcher = {
    isErrorState: () => {
      const control = this.control();
      return control.invalid && (control.touched || control.dirty);
    },
  };

  constructor() {
    const destroyRef = inject(DestroyRef);
    const changeDetector = inject(ChangeDetectorRef);
    // Keep the displayed text, enabled state and error state in step with the bound
    // control (form resets, products loaded for editing, markAllAsTouched on submit).
    toObservable(this.control)
      .pipe(
        switchMap((control) => control.events),
        takeUntilDestroyed(destroyRef),
      )
      .subscribe(() => {
        this.syncFromControl();
        changeDetector.markForCheck();
      });
    effect(() => {
      this.options();
      this.control();
      this.syncFromControl();
    });
    this.text.valueChanges
      .pipe(takeUntilDestroyed(destroyRef))
      .subscribe((value) => {
        this.typed.set(typeof value === "string" ? value : "");
      });
  }

  protected onFocus(input: HTMLInputElement): void {
    // Typing replaces the current choice instead of appending to its label.
    input.select();
  }

  protected onInput(): void {
    this.searching.set(true);
  }

  protected onSelected(event: MatAutocompleteSelectedEvent): void {
    const value = event.option.value as string;
    const control = this.control();
    if (control.value !== value) {
      control.setValue(value);
      control.markAsDirty();
    }
    control.markAsTouched();
    this.searching.set(false);
    this.syncFromControl();
  }

  protected onClosed(): void {
    // Typed text that was not picked from the list is discarded: clearing the box
    // clears the value, anything else restores the current choice.
    const control = this.control();
    if (!this.text.value.trim() && control.value !== "") {
      control.setValue("");
      control.markAsDirty();
    }
    control.markAsTouched();
    this.searching.set(false);
    this.syncFromControl();
  }

  protected onBlur(): void {
    // With the list open, blur may be a click on an option: `closed` handles it.
    if (this.trigger().panelOpen) return;
    this.onClosed();
  }

  private syncFromControl(): void {
    const control = this.control();
    if (control.disabled !== this.text.disabled) {
      if (control.disabled) this.text.disable({ emitEvent: false });
      else this.text.enable({ emitEvent: false });
    }
    if (this.searching()) return;
    const label =
      this.options().find((option) => option.value === control.value)?.label ??
      "";
    if (this.text.value !== label) this.text.setValue(label);
  }
}

function normalize(value: string): string {
  return value.toLocaleLowerCase().replace(/\s+/g, " ").trim();
}
