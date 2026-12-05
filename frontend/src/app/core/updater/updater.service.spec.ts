import { TestBed } from "@angular/core/testing";
import { MatDialog } from "@angular/material/dialog";
import { MatSnackBar } from "@angular/material/snack-bar";
import { of } from "rxjs";

import { UpdaterService } from "./updater.service";
import * as tauriCore from "@tauri-apps/api/core";
import * as tauriApp from "@tauri-apps/api/app";
import * as tauriUpdater from "@tauri-apps/plugin-updater";
import * as tauriProcess from "@tauri-apps/plugin-process";

jest.mock("@tauri-apps/api/core", () => ({
  isTauri: jest.fn(),
}));

jest.mock("@tauri-apps/api/app", () => ({
  getVersion: jest.fn(),
}));

jest.mock("@tauri-apps/plugin-updater", () => ({
  check: jest.fn(),
}));

jest.mock("@tauri-apps/plugin-process", () => ({
  relaunch: jest.fn(),
}));

describe("UpdaterService", () => {
  let service: UpdaterService;
  const snackBarMock = { open: jest.fn() };
  const dialogMock = { open: jest.fn() };

  beforeEach(() => {
    jest.clearAllMocks();
    (tauriCore.isTauri as jest.Mock).mockReturnValue(true);
    (tauriApp.getVersion as jest.Mock).mockResolvedValue("0.1.0");
    dialogMock.open.mockReturnValue({ afterClosed: () => of(undefined) });

    TestBed.configureTestingModule({
      providers: [
        UpdaterService,
        { provide: MatSnackBar, useValue: snackBarMock },
        { provide: MatDialog, useValue: dialogMock },
      ],
    });

    service = TestBed.inject(UpdaterService);
  });

  it("should be created and default to idle status", () => {
    expect(service).toBeTruthy();
    expect(service.status()).toBe("idle");
    expect(service.isUpdateAvailable()).toBe(false);
  });

  describe("checkForUpdates", () => {
    it("handles non-Tauri environments gracefully without checking", async () => {
      // Create a service in non-tauri mode
      (tauriCore.isTauri as jest.Mock).mockReturnValue(false);
      const webService = TestBed.runInInjectionContext(() => new UpdaterService());

      const result = await webService.checkForUpdates({ silent: false });

      expect(result).toBeNull();
      expect(tauriUpdater.check).not.toHaveBeenCalled();
      expect(snackBarMock.open).toHaveBeenCalledWith(
        expect.stringContaining("desktop application"),
        "Close",
        expect.any(Object),
      );
    });

    it("detects when no updates are available", async () => {
      (tauriUpdater.check as jest.Mock).mockResolvedValue(null);

      const result = await service.checkForUpdates({ silent: false });

      expect(result).toBeNull();
      expect(service.status()).toBe("up-to-date");
      expect(service.availableUpdate()).toBeNull();
      expect(snackBarMock.open).toHaveBeenCalledWith(
        expect.stringContaining("latest version"),
        "Close",
        expect.any(Object),
      );
    });

    it("detects available update and opens update dialog", async () => {
      const mockUpdate = {
        version: "0.2.0",
        currentVersion: "0.1.0",
        date: "2026-11-22T00:00:00Z",
        body: "New features and bug fixes",
        downloadAndInstall: jest.fn(),
        close: jest.fn(),
      };
      (tauriUpdater.check as jest.Mock).mockResolvedValue(mockUpdate);

      const result = await service.checkForUpdates({ openDialog: true });

      expect(result).toEqual({
        version: "0.2.0",
        currentVersion: "0.1.0",
        date: "2026-11-22T00:00:00Z",
        body: "New features and bug fixes",
      });
      expect(service.status()).toBe("available");
      expect(service.isUpdateAvailable()).toBe(true);
      expect(dialogMock.open).toHaveBeenCalled();
    });

    it("captures and handles update check errors", async () => {
      (tauriUpdater.check as jest.Mock).mockRejectedValue(
        new Error("Network connection timed out"),
      );

      const result = await service.checkForUpdates({ silent: false });

      expect(result).toBeNull();
      expect(service.status()).toBe("error");
      expect(service.errorMessage()).toBe("Network connection timed out");
      expect(snackBarMock.open).toHaveBeenCalledWith(
        expect.stringContaining("Network connection timed out"),
        "Close",
        expect.any(Object),
      );
    });
  });

  describe("downloadAndInstall", () => {
    it("reports progress and transitions to ready state upon completion", async () => {
      let progressCallback: (event: unknown) => void = () => {};
      const mockUpdate = {
        version: "0.2.0",
        currentVersion: "0.1.0",
        downloadAndInstall: jest.fn().mockImplementation((cb) => {
          progressCallback = cb;
          progressCallback({ event: "Started", data: { contentLength: 1000 } });
          progressCallback({ event: "Progress", data: { chunkLength: 500 } });
          progressCallback({ event: "Finished" });
          return Promise.resolve();
        }),
        close: jest.fn(),
      };
      (tauriUpdater.check as jest.Mock).mockResolvedValue(mockUpdate);
      await service.checkForUpdates({ openDialog: false });

      await service.downloadAndInstall();

      expect(mockUpdate.downloadAndInstall).toHaveBeenCalled();
      expect(service.status()).toBe("ready");
      expect(service.isUpdateReady()).toBe(true);
      expect(service.downloadProgress()).toBe(100);
    });

    it("handles download failures", async () => {
      const mockUpdate = {
        version: "0.2.0",
        currentVersion: "0.1.0",
        downloadAndInstall: jest.fn().mockRejectedValue(new Error("Disk full")),
        close: jest.fn(),
      };
      (tauriUpdater.check as jest.Mock).mockResolvedValue(mockUpdate);
      await service.checkForUpdates({ openDialog: false });

      await service.downloadAndInstall();

      expect(service.status()).toBe("error");
      expect(service.errorMessage()).toBe("Disk full");
    });
  });

  describe("relaunchApp", () => {
    it("calls relaunch when running in Tauri", async () => {
      await service.relaunchApp();
      expect(tauriProcess.relaunch).toHaveBeenCalled();
    });
  });

  describe("dismiss", () => {
    it("closes the active update and resets state to idle", async () => {
      const mockClose = jest.fn().mockResolvedValue(undefined);
      const mockUpdate = {
        version: "0.2.0",
        currentVersion: "0.1.0",
        downloadAndInstall: jest.fn(),
        close: mockClose,
      };
      (tauriUpdater.check as jest.Mock).mockResolvedValue(mockUpdate);
      await service.checkForUpdates({ openDialog: false });

      await service.dismiss();

      expect(mockClose).toHaveBeenCalled();
      expect(service.status()).toBe("idle");
    });
  });
});
