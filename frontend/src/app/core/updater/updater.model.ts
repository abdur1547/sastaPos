export type UpdateStatus =
  | "idle"
  | "checking"
  | "available"
  | "downloading"
  | "ready"
  | "up-to-date"
  | "error";

export interface UpdateInfo {
  readonly version: string;
  readonly currentVersion: string;
  readonly date?: string;
  readonly body?: string;
}

export interface UpdateProgress {
  readonly percentage: number;
  readonly downloadedBytes: number;
  readonly totalBytes: number;
}
