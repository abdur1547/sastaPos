/* eslint-disable @angular-eslint/component-selector */
import { ChangeDetectionStrategy, Component, input } from "@angular/core";

@Component({
  selector: "tr[app-table-empty]",
  template: `<td [attr.colspan]="colspan()">{{ message() }}</td>`,
  host: { class: "empty-row" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TableEmptyRowComponent {
  readonly colspan = input.required<number>();
  readonly message = input.required<string>();
}
