import { Injectable, inject } from "@angular/core";
import { MatDialog } from "@angular/material/dialog";
import { invoke, isTauri } from "@tauri-apps/api/core";

import {
  FileDownloadDialogComponent,
  FileDownloadDialogData,
} from "../../shared/components/file-download-dialog/file-download-dialog.component";

export interface SaveFileOptions {
  readonly fileName: string;
  readonly data: Blob | string;
  readonly showDialog?: boolean;
}

@Injectable({
  providedIn: "root",
})
export class FileExportService {
  private readonly dialog = inject(MatDialog);

  /**
   * Saves a Blob or string content to the local filesystem (in Tauri Downloads folder)
   * or triggers browser download if not running in Tauri, then displays a notification
   * dialog showing the saved file path with an "Open Folder" button.
   */
  async saveAndNotify(options: SaveFileOptions): Promise<string> {
    const { fileName, data, showDialog = true } = options;
    const blob =
      typeof data === "string"
        ? new Blob([data], { type: "text/csv;charset=utf-8;" })
        : data;

    let savedPath = "Downloads (browser default)";

    if (isTauri()) {
      const base64 = await this.blobToBase64(blob);
      savedPath = await invoke<string>("save_report_file", {
        fileName,
        base64Data: base64,
      });
    } else {
      this.triggerBrowserDownload(blob, fileName);
    }

    if (showDialog) {
      const dialogData: FileDownloadDialogData = {
        fileName,
        filePath: savedPath,
        canOpenFolder: isTauri(),
      };
      this.dialog.open(FileDownloadDialogComponent, {
        data: dialogData,
        width: "520px",
      });
    }

    return savedPath;
  }

  private blobToBase64(blob: Blob): Promise<string> {
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onloadend = () => {
        const dataUrl = reader.result as string;
        const commaIdx = dataUrl.indexOf(",");
        if (commaIdx >= 0) {
          resolve(dataUrl.substring(commaIdx + 1));
        } else {
          resolve(dataUrl);
        }
      };
      reader.onerror = () => reject(reader.error);
      reader.readAsDataURL(blob);
    });
  }

  private triggerBrowserDownload(blob: Blob, fileName: string): void {
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = fileName;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  }
}

