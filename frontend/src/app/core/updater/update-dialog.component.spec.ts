import { TestBed } from "@angular/core/testing";
import { MatDialogRef } from "@angular/material/dialog";
import { signal } from "@angular/core";

import { UpdateDialogComponent } from "./update-dialog.component";
import { UpdaterService } from "./updater.service";
import { UpdateInfo, UpdateStatus } from "./updater.model";

describe("UpdateDialogComponent", () => {
  let component: UpdateDialogComponent;
  const mockDialogRef = {
    close: jest.fn(),
  };

  const statusSignal = signal<UpdateStatus>("available");
  const updateSignal = signal<UpdateInfo | null>({
    version: "0.2.0",
    currentVersion: "0.1.0",
    date: "2026-11-22T00:00:00Z",
    body: "Bug fixes and improvements",
  });
  const progressSignal = signal<number>(0);
  const downloadedSignal = signal<number>(0);
  const totalSignal = signal<number>(10485760); // 10 MB
  const errorSignal = signal<string | null>(null);

  const mockUpdaterService = {
    status: statusSignal,
    availableUpdate: updateSignal,
    downloadProgress: progressSignal,
    downloadedBytes: downloadedSignal,
    totalBytes: totalSignal,
    errorMessage: errorSignal,
    currentVersion: signal("0.1.0"),
    downloadAndInstall: jest.fn(),
    relaunchApp: jest.fn(),
    dismiss: jest.fn(),
  };

  beforeEach(() => {
    jest.clearAllMocks();
    statusSignal.set("available");
    progressSignal.set(0);
    downloadedSignal.set(0);
    errorSignal.set(null);

    TestBed.configureTestingModule({
      imports: [UpdateDialogComponent],
      providers: [
        { provide: UpdaterService, useValue: mockUpdaterService },
        { provide: MatDialogRef, useValue: mockDialogRef },
      ],
    });

    const fixture = TestBed.createComponent(UpdateDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it("should create the dialog component", () => {
    expect(component).toBeTruthy();
    expect(component.update()?.version).toBe("0.2.0");
  });

  it("formats bytes accurately", () => {
    expect(component.formatBytes(0)).toBe("0 MB");
    expect(component.formatBytes(512000)).toBe("500 KB");
    expect(component.formatBytes(5242880)).toBe("5.0 MB");
  });

  it("triggers downloadAndInstall when startDownload is called", async () => {
    await component.startDownload();
    expect(mockUpdaterService.downloadAndInstall).toHaveBeenCalled();
  });

  it("triggers relaunchApp when relaunch is called", async () => {
    await component.relaunch();
    expect(mockUpdaterService.relaunchApp).toHaveBeenCalled();
  });

  it("closes dialog when not actively downloading", () => {
    component.close();
    expect(mockDialogRef.close).toHaveBeenCalled();
  });

  it("prevents manual closing while downloading", () => {
    statusSignal.set("downloading");
    component.close();
    expect(mockDialogRef.close).not.toHaveBeenCalled();
  });
});
