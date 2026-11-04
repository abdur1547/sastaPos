import {
  ChangeDetectionStrategy,
  Component,
  input,
  output,
} from "@angular/core";
import { MatChipsModule } from "@angular/material/chips";

import { PendingBill } from "../../models/sell.model";

@Component({
  selector: "app-pending-bills-bar",
  imports: [MatChipsModule],
  templateUrl: "./pending-bills-bar.component.html",
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PendingBillsBarComponent {
  readonly bills = input<readonly PendingBill[]>([]);
  readonly resumed = output<string>();
  readonly removed = output<string>();
}
