import { Component, signal } from "@angular/core";
import { ComponentFixture, TestBed } from "@angular/core/testing";
import { FormControl, Validators } from "@angular/forms";

import { SearchSelectComponent } from "./search-select.component";
import { SearchSelectOption } from "./search-select.model";

const UNITS: readonly SearchSelectOption[] = [
  { value: "kg", label: "Kilogram (kg)" },
  { value: "g", label: "Gram (g)" },
  { value: "pcs", label: "Pieces (pcs)" },
  { value: "ctn-24", label: "Carton of 24 (ctn-24)" },
];

@Component({
  imports: [SearchSelectComponent],
  template: `<app-search-select
    label="Unit of measure"
    icon="straighten"
    searchPlaceholder="Search units..."
    [control]="control"
    [options]="options()"
    [emptyLabel]="emptyLabel()"
    [errorMessage]="control.invalid ? 'This field is required.' : ''"
  />`,
})
class HostComponent {
  readonly control = new FormControl("", {
    nonNullable: true,
    validators: Validators.required,
  });
  readonly options = signal(UNITS);
  readonly emptyLabel = signal("");
}

describe("SearchSelectComponent", () => {
  let fixture: ComponentFixture<HostComponent>;
  let host: HostComponent;

  const field = () =>
    fixture.nativeElement.querySelector("input[matInput]") as HTMLInputElement;
  const options = () =>
    Array.from(document.querySelectorAll<HTMLElement>("mat-option"));
  const optionLabels = () =>
    options().map((option) => option.textContent?.trim());

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  async function focus(): Promise<void> {
    field().dispatchEvent(new Event("focusin"));
    field().focus();
    await settle();
  }

  async function type(value: string): Promise<void> {
    field().value = value;
    field().dispatchEvent(new Event("input"));
    await settle();
  }

  async function pick(label: string): Promise<void> {
    options()
      .find((option) => option.textContent?.includes(label))!
      .click();
    await settle();
  }

  beforeEach(() => {
    fixture = TestBed.createComponent(HostComponent);
    host = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => {
    document.querySelectorAll(".cdk-overlay-container").forEach((el) => {
      el.innerHTML = "";
    });
  });

  it("renders like the Sell product search: an outlined text input with icon and placeholder", () => {
    const root: HTMLElement = fixture.nativeElement;
    expect(field().type).toBe("text");
    expect(field().placeholder).toBe("Search units...");
    expect(root.querySelector("mat-icon")?.textContent).toContain("straighten");
    expect(root.querySelector("mat-select")).toBeNull();
  });

  it("lists every option when focused", async () => {
    await focus();
    expect(optionLabels()).toEqual(UNITS.map((unit) => unit.label));
  });

  it("filters by name or code as you type, case-insensitively, across words", async () => {
    await focus();
    await type("KILO");
    expect(optionLabels()).toEqual(["Kilogram (kg)"]);
    await type("pcs");
    expect(optionLabels()).toEqual(["Pieces (pcs)"]);
    await type("carton 24");
    expect(optionLabels()).toEqual(["Carton of 24 (ctn-24)"]);
  });

  it("shows a disabled no-matches row", async () => {
    await focus();
    await type("litre");
    expect(optionLabels()).toEqual(['No matches for "litre"']);
    expect(options()[0].getAttribute("aria-disabled")).toBe("true");
  });

  it("stores the option value and shows its label once picked", async () => {
    await focus();
    await type("gram");
    await pick("Gram (g)");
    expect(host.control.value).toBe("g");
    expect(host.control.dirty).toBe(true);
    expect(field().value).toBe("Gram (g)");
  });

  it("shows the label of a value set programmatically, e.g. editing a product or resetting", async () => {
    host.control.setValue("pcs");
    await settle();
    expect(field().value).toBe("Pieces (pcs)");
    host.control.reset();
    await settle();
    expect(field().value).toBe("");
  });

  it("restores the current choice when typed text is not picked", async () => {
    host.control.setValue("kg");
    await settle();
    await focus();
    await type("zzz");
    field().dispatchEvent(
      new KeyboardEvent("keydown", {
        key: "Escape",
        keyCode: 27,
        bubbles: true,
      }),
    );
    await settle();
    expect(host.control.value).toBe("kg");
    expect(field().value).toBe("Kilogram (kg)");
  });

  it("marks the control touched when leaving the field with the list closed", async () => {
    host.control.setValue("g");
    await settle();
    await focus();
    await type("half typed");
    field().dispatchEvent(
      new KeyboardEvent("keydown", {
        key: "Escape",
        keyCode: 27,
        bubbles: true,
      }),
    );
    await settle();
    field().dispatchEvent(new Event("blur"));
    await settle();
    expect(host.control.value).toBe("g");
    expect(host.control.touched).toBe(true);
    expect(field().value).toBe("Gram (g)");
  });

  it("clears a required value when the text is erased, showing the error", async () => {
    host.control.setValue("kg");
    await settle();
    await focus();
    await type("");
    field().dispatchEvent(
      new KeyboardEvent("keydown", {
        key: "Escape",
        keyCode: 27,
        bubbles: true,
      }),
    );
    await settle();
    expect(host.control.value).toBe("");
    expect(fixture.nativeElement.textContent).toContain(
      "This field is required.",
    );
  });

  it("offers an empty choice when emptyLabel is set", async () => {
    host.control.setValue("kg");
    host.emptyLabel.set("All units");
    await settle();
    expect(field().placeholder).toBe("All units");
    await focus();
    expect(optionLabels()[0]).toBe("All units");
    await pick("All units");
    expect(host.control.value).toBe("");
    expect(field().value).toBe("");
  });

  it("follows the bound control's disabled state", async () => {
    host.control.disable();
    await settle();
    expect(field().disabled).toBe(true);
    host.control.enable();
    await settle();
    expect(field().disabled).toBe(false);
  });

  it("shows the error message once the bound control is touched and invalid", async () => {
    host.control.markAsTouched();
    await settle();
    expect(fixture.nativeElement.textContent).toContain(
      "This field is required.",
    );
    expect(
      fixture.nativeElement.querySelector(".mat-form-field-invalid"),
    ).not.toBeNull();
  });
});
