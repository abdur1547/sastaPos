import { Component, signal } from "@angular/core";
import { ComponentFixture, TestBed } from "@angular/core/testing";
import { FormControl } from "@angular/forms";

import { SearchMultiSelectComponent } from "./search-multi-select.component";
import { SearchSelectOption } from "./search-select.model";

const TAXES: readonly SearchSelectOption[] = [
  { value: "gst", label: "Standard Sales Tax (GST18)" },
  { value: "fed", label: "FED Carbonated Beverages (FED_BEV_20)" },
  { value: "pra", label: "Punjab Sales Tax on Services (PRA_SERVICES_16)" },
];

@Component({
  imports: [SearchMultiSelectComponent],
  template: `<app-search-multi-select
    label="Tax categories"
    icon="receipt_long"
    searchPlaceholder="Search tax categories..."
    [control]="control"
    [options]="options()"
  />`,
})
class HostComponent {
  readonly control = new FormControl<string[]>([], { nonNullable: true });
  readonly options = signal(TAXES);
}

describe("SearchMultiSelectComponent", () => {
  let fixture: ComponentFixture<HostComponent>;
  let host: HostComponent;

  const field = () =>
    fixture.nativeElement.querySelector("input") as HTMLInputElement;
  const options = () =>
    Array.from(document.querySelectorAll<HTMLElement>("mat-option"));
  const optionLabels = () =>
    options().map((option) => option.textContent?.trim());
  const chipLabels = () =>
    Array.from(
      fixture.nativeElement.querySelectorAll("mat-chip-row"),
    ).map((chip) => (chip as HTMLElement).textContent?.replace("cancel", "").trim());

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

  it("renders a searchable text input with icon and placeholder, not a mat-select", () => {
    const root = fixture.nativeElement as HTMLElement;
    expect(field().placeholder).toBe("Search tax categories...");
    expect(root.querySelector("mat-icon")?.textContent).toContain("receipt_long");
    expect(root.querySelector("mat-select")).toBeNull();
  });

  it("lists every option when focused", async () => {
    await focus();
    expect(optionLabels()).toEqual(TAXES.map((tax) => tax.label));
  });

  it("filters by name or code as you type, case-insensitively, across words", async () => {
    await focus();
    await type("punjab");
    expect(optionLabels()).toEqual([TAXES[2].label]);
    await type("fed bev");
    expect(optionLabels()).toEqual([TAXES[1].label]);
    await type("zzz");
    expect(optionLabels()).toEqual(['No matches for "zzz"']);
  });

  it("adds picked options as chips and hides them from the list", async () => {
    await focus();
    await pick("Standard");
    await focus();
    await pick("Punjab");

    expect(host.control.value).toEqual(["gst", "pra"]);
    expect(host.control.dirty).toBe(true);
    expect(chipLabels()).toEqual([TAXES[0].label, TAXES[2].label]);
    expect(field().value).toBe("");

    await focus();
    expect(optionLabels()).toEqual([TAXES[1].label]);
  });

  it("removes a chip from the value", async () => {
    host.control.setValue(["gst", "fed"]);
    await settle();

    (
      fixture.nativeElement.querySelector(
        'button[aria-label="Remove ' + TAXES[0].label + '"]',
      ) as HTMLButtonElement
    ).click();
    await settle();

    expect(host.control.value).toEqual(["fed"]);
    expect(chipLabels()).toEqual([TAXES[1].label]);
  });

  it("shows chips for values set programmatically, e.g. editing a product or resetting", async () => {
    host.control.setValue(["fed"]);
    await settle();
    expect(chipLabels()).toEqual([TAXES[1].label]);

    host.control.reset();
    await settle();
    expect(chipLabels()).toEqual([]);
  });
});
