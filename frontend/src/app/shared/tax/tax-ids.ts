import { AbstractControl, ValidationErrors, ValidatorFn } from "@angular/forms";

/**
 * Pakistani tax IDs, stored as digits only in the form FBR Digital Invoicing takes. Mirrors the
 * backend's TaxValidator and the database CHECK constraints:
 * - NTN: 7 digits, or a 13-digit CNIC for an individual.
 * - CNIC and STRN: 13 digits.
 * People type dashes and spaces (35202-1234567-1); those are removed, nothing else is changed.
 */
export type TaxIdKind = "ntn" | "cnic" | "strn";

const RULES: Record<TaxIdKind, { pattern: RegExp; message: string }> = {
  ntn: {
    pattern: /^(\d{7}|\d{13})$/,
    message: "NTN must be 7 digits (NTN) or 13 digits (CNIC).",
  },
  cnic: { pattern: /^\d{13}$/, message: "CNIC must be 13 digits." },
  strn: { pattern: /^\d{13}$/, message: "STRN must be 13 digits." },
};

/** Removes dashes and spaces; returns "" for a blank value. */
export function normalizeTaxId(value: string | null | undefined): string {
  return (value ?? "").replace(/[\s-]/g, "");
}

/** The problem with a value, or null when it is blank or valid. */
export function taxIdError(
  kind: TaxIdKind,
  value: string | null | undefined,
): string | null {
  const normalized = normalizeTaxId(value);
  if (!normalized) return null;
  return RULES[kind].pattern.test(normalized) ? null : RULES[kind].message;
}

/** Form validator: blank passes (add Validators.required when needed), otherwise `{ taxId: message }`. */
export function taxIdValidator(kind: TaxIdKind): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const error = taxIdError(kind, control.value as string | null);
    return error ? { taxId: error } : null;
  };
}
