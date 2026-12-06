import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  viewChild,
} from "@angular/core";
import {
  AbstractControl,
  FormBuilder,
  FormGroupDirective,
  ReactiveFormsModule,
  Validators,
} from "@angular/forms";
import { MatButtonModule } from "@angular/material/button";
import { MatFormFieldModule } from "@angular/material/form-field";
import { MatIconModule } from "@angular/material/icon";
import { MatInputModule } from "@angular/material/input";
import { MatProgressSpinnerModule } from "@angular/material/progress-spinner";
import { MatSlideToggleModule } from "@angular/material/slide-toggle";

import { FormAlertComponent } from "../../../../shared/components/form-alert/form-alert.component";
import { normalizeTaxId, taxIdValidator } from "../../../../shared/tax/tax-ids";
import { Customer } from "../../customer.model";
import { CustomerFormValue } from "./customer-form.model";

const MAX_TEXT = 255;

/** One form for both creating and editing a customer; pass `customer` to edit. */
@Component({
  selector: "app-customer-form",
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressSpinnerModule,
    MatSlideToggleModule,
    FormAlertComponent,
  ],
  templateUrl: "./customer-form.component.html",
  host: { class: "block" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CustomerFormComponent {
  readonly customer = input<Customer | null>(null);
  readonly saving = input(false);
  readonly errorMessage = input("");

  readonly submitted = output<CustomerFormValue>();
  private readonly formDirective = viewChild(FormGroupDirective);
  readonly cancelled = output<void>();

  protected readonly isEdit = computed(() => this.customer() !== null);
  protected readonly balanceLabel = computed(() => {
    const balance = Number(this.customer()?.accountBalance ?? 0);
    if (balance > 0) {
      return `Owes the store Rs ${this.customer()!.accountBalance}`;
    }
    return balance < 0
      ? `Store owes the customer Rs ${this.customer()!.accountBalance.replace("-", "")}`
      : "Settled";
  });

  private readonly formBuilder = inject(FormBuilder).nonNullable;
  protected readonly form = this.formBuilder.group({
    name: ["", [Validators.required, Validators.maxLength(MAX_TEXT)]],
    phoneNumber: ["", Validators.maxLength(MAX_TEXT)],
    ntn: ["", taxIdValidator("ntn")],
    status: [true],
  });

  constructor() {
    effect(() => {
      const customer = this.customer();
      if (!customer) {
        return;
      }
      this.form.reset({
        name: customer.name,
        phoneNumber: customer.phoneNumber ?? "",
        ntn: customer.ntn ?? "",
        status: customer.status === "ACTIVE",
      });
    });
  }

  protected submit(): void {
    if (this.saving()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const value = this.form.getRawValue();
    this.submitted.emit({
      ...value,
      ntn: normalizeTaxId(value.ntn),
      status: value.status ? "ACTIVE" : "INACTIVE",
    });
  }

  reset(): void {
    // resetForm() also clears the directive's submitted flag so errors don't reappear.
    const directive = this.formDirective();
    if (directive) {
      directive.resetForm();
    } else {
      this.form.reset();
    }
  }

  hasDraft(): boolean {
    return this.form.dirty;
  }

  protected fieldError(control: AbstractControl): string {
    const errors = control.errors;
    if (!errors) {
      return "";
    }
    if (errors["required"]) {
      return "This field is required.";
    }
    if (errors["maxlength"]) {
      return `Must be at most ${errors["maxlength"].requiredLength} characters.`;
    }
    if (errors["taxId"]) {
      return errors["taxId"] as string;
    }
    return "This value is invalid.";
  }
}
