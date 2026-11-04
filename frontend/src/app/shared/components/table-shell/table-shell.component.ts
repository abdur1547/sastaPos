import { ChangeDetectionStrategy, Component, input } from "@angular/core";
import { MatProgressBarModule } from "@angular/material/progress-bar";

@Component({
  selector: "app-table-shell",
  imports: [MatProgressBarModule],
  template: `
    <div
      class="table-scroll"
      tabindex="0"
      role="region"
      [attr.aria-label]="ariaLabel()"
      [attr.aria-busy]="loading()"
    >
      @if (loading()) {
        <mat-progress-bar class="loading-bar" mode="indeterminate" />
      }
      <ng-content />
    </div>
  `,
  host: { class: "flex flex-col min-h-0 flex-1" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AppTableShellComponent {
  readonly loading = input(false);
  readonly ariaLabel = input("Data table");
}
