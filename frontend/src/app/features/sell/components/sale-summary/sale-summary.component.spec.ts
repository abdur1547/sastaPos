import { FormControl } from "@angular/forms";
import { ComponentFixture, TestBed } from "@angular/core/testing";
import { SaleSummaryComponent } from "./sale-summary.component";

describe("SaleSummaryComponent", () => {
  let component: SaleSummaryComponent;
  let fixture: ComponentFixture<SaleSummaryComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [SaleSummaryComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(SaleSummaryComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput(
      "discount",
      new FormControl<number | null>(0),
    );
    await fixture.whenStable();
  });

  it("should create", () => {
    expect(component).toBeTruthy();
  });
});
