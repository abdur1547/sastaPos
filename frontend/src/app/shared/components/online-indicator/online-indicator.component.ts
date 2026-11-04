import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
} from "@angular/core";
import { MatTooltipModule } from "@angular/material/tooltip";
import { OnlineService } from "../../../core/network/online.service";

@Component({
  selector: "app-online-indicator",
  standalone: true,
  imports: [MatTooltipModule],
  templateUrl: "./online-indicator.component.html",
  styleUrl: "./online-indicator.component.scss",
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OnlineIndicatorComponent {
  protected readonly network = inject(OnlineService);

  readonly isOnline = computed(() => this.network.online());
  readonly isChecking = computed(() => this.network.checking());
  readonly backendOnline = computed(() => this.network.backendOnline());
  readonly powersyncOnline = computed(() => this.network.powersyncOnline());
  readonly lastChecked = computed(() => this.network.lastChecked());

  readonly statusLabel = computed(() => {
    return this.isOnline() ? "Online" : "Offline";
  });

  readonly statusTooltip = computed(() => {
    const timeStr = this.lastChecked()
      ? ` · Checked at ${this.lastChecked()?.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}`
      : "";

    if (this.isOnline()) {
      return `System online · Connected${timeStr} (click to recheck)`;
    }

    if (!this.backendOnline() && !this.powersyncOnline()) {
      return `System offline · Connection lost${timeStr} (click to recheck)`;
    }
    if (!this.backendOnline()) {
      return `System offline · Backend unreachable${timeStr} (click to recheck)`;
    }
    if (!this.powersyncOnline()) {
      return `System offline · PowerSync unreachable${timeStr} (click to recheck)`;
    }
    return `System offline · Connection lost${timeStr} (click to recheck)`;
  });

  checkNow(): void {
    void this.network.checkOnline();
  }
}

