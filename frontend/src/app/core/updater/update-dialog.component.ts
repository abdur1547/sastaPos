import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
} from "@angular/core";
import { DatePipe } from "@angular/common";
import { MatButtonModule } from "@angular/material/button";
import { MatDialogModule, MatDialogRef } from "@angular/material/dialog";
import { MatIconModule } from "@angular/material/icon";
import { MatProgressBarModule } from "@angular/material/progress-bar";

import { UpdaterService } from "./updater.service";

@Component({
  selector: "app-update-dialog",
  imports: [
    DatePipe,
    MatDialogModule,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
  ],
  templateUrl: "./update-dialog.component.html",
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UpdateDialogComponent {
  protected readonly updater = inject(UpdaterService);
  protected readonly dialogRef = inject(MatDialogRef<UpdateDialogComponent>);

  readonly update = computed(() => this.updater.availableUpdate());
  readonly status = computed(() => this.updater.status());
  readonly progress = computed(() => this.updater.downloadProgress());
  readonly errorMessage = computed(() => this.updater.errorMessage());

  readonly formattedDownloaded = computed(() => {
    return this.formatBytes(this.updater.downloadedBytes());
  });

  readonly formattedTotal = computed(() => {
    return this.formatBytes(this.updater.totalBytes());
  });

  formatBytes(bytes: number): string {
    if (!bytes || bytes <= 0) return "0 MB";
    const mb = bytes / (1024 * 1024);
    if (mb < 1) {
      const kb = bytes / 1024;
      return `${kb.toFixed(0)} KB`;
    }
    return `${mb.toFixed(1)} MB`;
  }

  async startDownload(): Promise<void> {
    await this.updater.downloadAndInstall();
  }

  async relaunch(): Promise<void> {
    await this.updater.relaunchApp();
  }

  close(): void {
    if (this.status() !== "downloading") {
      this.dialogRef.close();
    }
  }

  async dismiss(): Promise<void> {
    await this.updater.dismiss();
  }
}
