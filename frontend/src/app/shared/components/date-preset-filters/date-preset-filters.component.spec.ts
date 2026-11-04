import { Component } from "@angular/core";
import { ComponentFixture, TestBed } from "@angular/core/testing";
import { FormControl, FormGroup, ReactiveFormsModule } from "@angular/forms";
import { By } from "@angular/platform-browser";
import { provideNoopAnimations } from "@angular/platform-browser/animations";

import { DatePreset } from "../../models/ledger.model";
import { DatePresetFiltersComponent } from "./date-preset-filters.component";

@Component({
  imports: [ReactiveFormsModule, DatePresetFiltersComponent],
  template: `
    <app-date-preset-filters
      [datePresetControl]="presetControl"
      [customRangeGroup]="rangeGroup"
    />
  `,
})
class TestHostComponent {
  presetControl = new FormControl<DatePreset>("today");
  rangeGroup = new FormGroup({
    start: new FormControl<Date | null>(null),
    end: new FormControl<Date | null>(null),
  });
}

describe("DatePresetFiltersComponent", () => {
  let fixture: ComponentFixture<TestHostComponent>;
  let component: TestHostComponent;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TestHostComponent],
      providers: [provideNoopAnimations()],
    }).compileComponents();

    fixture = TestBed.createComponent(TestHostComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it("renders period select dropdown", () => {
    const select = fixture.debugElement.query(By.css("mat-select"));
    expect(select).toBeTruthy();
  });

  it("does not render date range input when preset is not custom", () => {
    const rangeInput = fixture.debugElement.query(
      By.css("mat-date-range-input"),
    );
    expect(rangeInput).toBeFalsy();
  });

  it("renders date range input when preset is custom", () => {
    component.presetControl.setValue("custom");
    fixture.detectChanges();

    const rangeInput = fixture.debugElement.query(
      By.css("mat-date-range-input"),
    );
    expect(rangeInput).toBeTruthy();
  });
});

