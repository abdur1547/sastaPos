import {
  Injectable,
  computed,
  inject,
  signal,
} from "@angular/core";
import { MatDialog, MatDialogRef } from "@angular/material/dialog";
import { MatSnackBar } from "@angular/material/snack-bar";
import { getVersion } from "@tauri-apps/api/app";
import { isTauri } from "@tauri-apps/api/core";
import { check, DownloadEvent, Update } from "@tauri-apps/plugin-updater";
import { relaunch } from "@tauri-apps/plugin-process";

import { UpdateInfo, UpdateProgress, UpdateStatus } from "./updater.model";
import { UpdateDialogComponent } from "./update-dialog.component";

@Injectable({
  providedIn: "root",
})
export class UpdaterService {
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  private activeUpdate: Update | null = null;
  private dialogRef: MatDialogRef<UpdateDialogComponent> | null = null;

  readonly isTauriApp = isTauri();
  readonly status = signal<UpdateStatus>("idle");
  readonly currentVersion = signal<string>("0.1.0");
  readonly availableUpdate = signal<UpdateInfo | null>(null);
  readonly downloadProgress = signal<number>(0);
  readonly downloadedBytes = signal<number>(0);
  readonly totalBytes = signal<number>(0);
  readonly errorMessage = signal<string | null>(null);
  readonly lastChecked = signal<Date | null>(null);

  readonly isChecking = computed(() => this.status() === "checking");
  readonly isUpdateAvailable = computed(() => this.status() === "available");
  readonly isDownloading = computed(() => this.status() === "downloading");
  readonly isUpdateReady = computed(() => this.status() === "ready");
  readonly hasError = computed(() => this.status() === "error");

  readonly progressInfo = computed<UpdateProgress>(() => ({
    percentage: this.downloadProgress(),
    downloadedBytes: this.downloadedBytes(),
    totalBytes: this.totalBytes(),
  }));

  constructor() {
    void this.initVersion();
  }

  private async initVersion(): Promise<void> {
    if (this.isTauriApp) {
      try {
        const ver = await getVersion();
        if (ver) {
          this.currentVersion.set(ver);
        }
      } catch {
        // Fallback to default version if getVersion fails
      }
    }
  }

  /**
   * Checks for an available update.
   * @param options.silent If true, suppresses snackbar when no updates are found.
   * @param options.openDialog If true, automatically opens the dialog when an update is found.
   */
  async checkForUpdates(options?: {
    silent?: boolean;
    openDialog?: boolean;
  }): Promise<UpdateInfo | null> {
    if (!this.isTauriApp) {
      if (!options?.silent) {
        this.snackBar.open(
          "Automatic updates are only active in the desktop application.",
          "Close",
          { duration: 3500 },
        );
      }
      return null;
    }

    if (this.isChecking() || this.isDownloading()) {
      return this.availableUpdate();
    }

    this.status.set("checking");
    this.errorMessage.set(null);

    try {
      const update = await check();
      this.lastChecked.set(new Date());

      if (update) {
        this.activeUpdate = update;
        const info: UpdateInfo = {
          version: update.version,
          currentVersion: update.currentVersion || this.currentVersion(),
          date: update.date,
          body: update.body,
        };
        this.availableUpdate.set(info);
        this.status.set("available");

        if (options?.openDialog !== false) {
          this.openUpdateDialog();
        }
        return info;
      }

      this.activeUpdate = null;
      this.availableUpdate.set(null);
      this.status.set("up-to-date");

      if (!options?.silent) {
        this.snackBar.open(
          `You're on the latest version (v${this.currentVersion()}).`,
          "Close",
          { duration: 3000 },
        );
      }
      return null;
    } catch (err: unknown) {
      const msg =
        err instanceof Error
          ? err.message
          : typeof err === "string"
            ? err
            : "Failed to check for updates";
      this.errorMessage.set(msg);
      this.status.set("error");

      if (!options?.silent) {
        this.snackBar.open(`Update check error: ${msg}`, "Close", {
          duration: 5000,
        });
      }
      return null;
    }
  }

  /**
   * Downloads and installs the active update, reporting progress.
   */
  async downloadAndInstall(): Promise<void> {
    if (!this.activeUpdate) {
      this.errorMessage.set("No update is currently pending download.");
      return;
    }

    this.status.set("downloading");
    this.downloadProgress.set(0);
    this.downloadedBytes.set(0);
    this.totalBytes.set(0);
    this.errorMessage.set(null);

    try {
      await this.activeUpdate.downloadAndInstall((event: DownloadEvent) => {
        if (event.event === "Started") {
          const total = event.data.contentLength ?? 0;
          this.totalBytes.set(total);
        } else if (event.event === "Progress") {
          this.downloadedBytes.update((cur) => cur + event.data.chunkLength);
          const total = this.totalBytes();
          if (total > 0) {
            const pct = Math.min(
              100,
              Math.round((this.downloadedBytes() / total) * 100),
            );
            this.downloadProgress.set(pct);
          }
        } else if (event.event === "Finished") {
          this.downloadProgress.set(100);
        }
      });

      this.status.set("ready");
    } catch (err: unknown) {
      const msg =
        err instanceof Error
          ? err.message
          : typeof err === "string"
            ? err
            : "Failed to download and install update";
      this.errorMessage.set(msg);
      this.status.set("error");
    }
  }

  /**
   * Relaunches the desktop application to apply the installed update.
   */
  async relaunchApp(): Promise<void> {
    if (this.isTauriApp) {
      try {
        await relaunch();
      } catch (err) {
        console.error("Failed to relaunch application", err);
      }
    }
  }

  /**
   * Opens the Update notification modal/dialog.
   */
  openUpdateDialog(): void {
    if (this.dialogRef) {
      return;
    }

    this.dialogRef = this.dialog.open(UpdateDialogComponent, {
      width: "520px",
      disableClose: this.isDownloading(),
    });

    this.dialogRef.afterClosed().subscribe(() => {
      this.dialogRef = null;
    });
  }

  /**
   * Dismisses the active update and releases background resources.
   */
  async dismiss(): Promise<void> {
    if (this.activeUpdate) {
      try {
        await this.activeUpdate.close();
      } catch {
        // Ignore close errors
      }
      this.activeUpdate = null;
    }
    this.status.set("idle");
    if (this.dialogRef) {
      this.dialogRef.close();
      this.dialogRef = null;
    }
  }
}
