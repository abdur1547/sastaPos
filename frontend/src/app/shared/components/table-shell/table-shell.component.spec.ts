import { Component, signal } from "@angular/core";
import { ComponentFixture, TestBed } from "@angular/core/testing";
import { By } from "@angular/platform-browser";

import {
  AppTableShellComponent,
  TableEmptyRowComponent,
  AppTableRowDirective,
} from "./index";

@Component({
  imports: [
    AppTableShellComponent,
    TableEmptyRowComponent,
    AppTableRowDirective,
  ],
  template: `
    <app-table-shell [loading]="loading()" ariaLabel="Test Table">
      <table>
        <tbody>
          @if (items().length === 0) {
            <tr app-table-empty [colspan]="3" message="No data available"></tr>
          } @else {
            @for (item of items(); track item) {
              <tr
                appTableRow
                [selectable]="selectable()"
                [ariaLabel]="'Row ' + item"
                (rowAction)="onRowAction(item)"
              >
                <td>{{ item }}</td>
              </tr>
            }
          }
        </tbody>
      </table>
    </app-table-shell>
  `,
})
class TestHostComponent {
  loading = signal(false);
  selectable = signal(true);
  items = signal<string[]>(["Item 1", "Item 2"]);
  selectedItem: string | null = null;

  onRowAction(item: string): void {
    this.selectedItem = item;
  }
}

describe("AppTableShellComponent", () => {
  let fixture: ComponentFixture<TestHostComponent>;
  let component: TestHostComponent;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TestHostComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(TestHostComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it("renders table scroll container with accessibility attributes", () => {
    const scrollEl = fixture.debugElement.query(By.css(".table-scroll"));
    expect(scrollEl).toBeTruthy();
    expect(scrollEl.nativeElement.getAttribute("role")).toBe("region");
    expect(scrollEl.nativeElement.getAttribute("aria-label")).toBe(
      "Test Table",
    );
    expect(scrollEl.nativeElement.getAttribute("tabindex")).toBe("0");
  });

  it("shows progress bar when loading is true", () => {
    component.loading.set(true);
    fixture.detectChanges();

    const progressBar = fixture.debugElement.query(By.css("mat-progress-bar"));
    expect(progressBar).toBeTruthy();
    expect(progressBar.nativeElement.classList.contains("loading-bar")).toBe(
      true,
    );
  });

  it("hides progress bar when loading is false", () => {
    component.loading.set(false);
    fixture.detectChanges();

    const progressBar = fixture.debugElement.query(By.css("mat-progress-bar"));
    expect(progressBar).toBeFalsy();
  });

  it("renders empty row with colspan and message when items are empty", () => {
    component.items.set([]);
    fixture.detectChanges();

    const emptyRow = fixture.debugElement.query(By.css("tr.empty-row"));
    expect(emptyRow).toBeTruthy();
    const td = emptyRow.query(By.css("td"));
    expect(td.nativeElement.getAttribute("colspan")).toBe("3");
    expect(td.nativeElement.textContent?.trim()).toBe("No data available");
  });

  it("supports row accessibility attributes and click events", () => {
    const rows = fixture.debugElement.queryAll(
      By.directive(AppTableRowDirective),
    );
    expect(rows.length).toBe(2);

    const firstRow = rows[0];
    expect(firstRow.nativeElement.getAttribute("tabindex")).toBe("0");
    expect(firstRow.nativeElement.getAttribute("role")).toBe("link");
    expect(firstRow.nativeElement.getAttribute("aria-label")).toBe(
      "Row Item 1",
    );
    expect(firstRow.nativeElement.style.cursor).toBe("pointer");

    firstRow.nativeElement.click();
    expect(component.selectedItem).toBe("Item 1");
  });

  it("triggers row action on Enter and Space keys", () => {
    const rows = fixture.debugElement.queryAll(
      By.directive(AppTableRowDirective),
    );
    const firstRow = rows[0];

    firstRow.triggerEventHandler("keydown.enter", {
      preventDefault: jest.fn(),
    });
    expect(component.selectedItem).toBe("Item 1");

    component.selectedItem = null;
    firstRow.triggerEventHandler("keydown.space", {
      preventDefault: jest.fn(),
    });
    expect(component.selectedItem).toBe("Item 1");
  });

  it("disables row interaction when selectable is false", () => {
    component.selectable.set(false);
    fixture.detectChanges();

    const rows = fixture.debugElement.queryAll(
      By.directive(AppTableRowDirective),
    );
    const firstRow = rows[0];

    expect(firstRow.nativeElement.getAttribute("tabindex")).toBeNull();
    expect(firstRow.nativeElement.getAttribute("role")).toBeNull();
    expect(firstRow.nativeElement.getAttribute("aria-label")).toBeNull();
    expect(firstRow.nativeElement.style.cursor).toBe("default");

    firstRow.nativeElement.click();
    expect(component.selectedItem).toBeNull();
  });
});
