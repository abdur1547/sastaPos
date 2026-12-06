import { FormControl } from "@angular/forms";

import { normalizeTaxId, taxIdError, taxIdValidator } from "./tax-ids";

describe("tax IDs", () => {
  it("removes dashes and spaces only", () => {
    expect(normalizeTaxId(" 35202-1234567-1 ")).toBe("3520212345671");
    expect(normalizeTaxId("12 34 567")).toBe("1234567");
    expect(normalizeTaxId("NTN-777")).toBe("NTN777");
    expect(normalizeTaxId(null)).toBe("");
  });

  it("accepts an NTN of 7 digits or a 13-digit CNIC, nothing else", () => {
    expect(taxIdError("ntn", "1234567")).toBeNull();
    expect(taxIdError("ntn", "123-4567")).toBeNull();
    expect(taxIdError("ntn", "35202-1234567-1")).toBeNull();
    expect(taxIdError("ntn", "1234567-8")).toBe(
      "NTN must be 7 digits (NTN) or 13 digits (CNIC).",
    );
    expect(taxIdError("ntn", "123456")).not.toBeNull();
    expect(taxIdError("ntn", "12345678901234")).not.toBeNull();
    expect(taxIdError("ntn", "ABC1234")).not.toBeNull();
  });

  it("requires 13 digits for CNIC and STRN", () => {
    expect(taxIdError("cnic", "35202-1234567-1")).toBeNull();
    expect(taxIdError("cnic", "1234567")).toBe("CNIC must be 13 digits.");
    expect(taxIdError("strn", "17-00-3765-001-91")).toBeNull();
    expect(taxIdError("strn", "1234567-8")).toBe("STRN must be 13 digits.");
  });

  it("lets blank values through so required stays a separate rule", () => {
    expect(taxIdError("strn", "")).toBeNull();
    expect(taxIdError("ntn", "   ")).toBeNull();
  });

  it("reports the message under the taxId error key", () => {
    const control = new FormControl("1234567-8", {
      validators: taxIdValidator("ntn"),
    });
    expect(control.errors).toEqual({
      taxId: "NTN must be 7 digits (NTN) or 13 digits (CNIC).",
    });
    control.setValue("1234567");
    expect(control.errors).toBeNull();
  });
});
