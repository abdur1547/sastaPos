import { ChangeDetectionStrategy, Component, inject } from "@angular/core";
import { MatButtonModule } from "@angular/material/button";
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from "@angular/material/dialog";
import { MatIconModule } from "@angular/material/icon";
import { invoke, isTauri } from "@tauri-apps/api/core";

export interface FileDownloadDialogData {
  readonly fileName: string;
  readonly filePath: string;
  readonly canOpenFolder?: boolean;
}

@Component({
  selector: "app-file-download-dialog",
  imports: [MatDialogModule, MatButtonModule, MatIconModule],
  templateUrl: "./file-download-dialog.component.html",
  styleUrl: "./file-download-dialog.component.css",
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FileDownloadDialogComponent {
  private readonly dialogRef = inject(MatDialogRef<FileDownloadDialogComponent>);
  protected readonly data = inject<FileDownloadDialogData>(MAT_DIALOG_DATA);
  protected readonly canOpen = this.data.canOpenFolder ?? isTauri();

  protected async openFolder(): Promise<void> {
    try {
      if (isTauri() && this.data.filePath) {
        await invoke("open_file_folder", { filePath: this.data.filePath });
      }
    } catch (e) {
      console.error("Failed to open folder", e);
    }
  }

  protected close(): void {
    this.dialogRef.close();
  }
}

