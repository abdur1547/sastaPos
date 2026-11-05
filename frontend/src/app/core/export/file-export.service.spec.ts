import { TestBed } from "@angular/core/testing";
import { MatDialog } from "@angular/material/dialog";
import { invoke, isTauri } from "@tauri-apps/api/core";

import { FileExportService } from "./file-export.service";
import { FileDownloadDialogComponent } from "../../shared/components/file-download-dialog/file-download-dialog.component";

jest.mock("@tauri-apps/api/core", () => ({
  invoke: jest.fn(),
  isTauri: jest.fn(),
}));

describe("FileExportService", () => {
  let service: FileExportService;
  const mockDialog = {
    open: jest.fn(),
  };

  beforeEach(() => {
    jest.clearAllMocks();
    if (!window.URL.createObjectURL) {
      window.URL.createObjectURL = jest.fn(() => "blob:mock");
    }
    if (!window.URL.revokeObjectURL) {
      window.URL.revokeObjectURL = jest.fn();
    }
    TestBed.configureTestingModule({
      providers: [
        FileExportService,
        { provide: MatDialog, useValue: mockDialog },
      ],
    });
    service = TestBed.inject(FileExportService);
  });

  it("saves file via Tauri command and opens dialog when isTauri is true", async () => {
    jest.mocked(isTauri).mockReturnValue(true);
    jest
      .mocked(invoke)
      .mockResolvedValue("/home/test/Downloads/report.csv");

    const path = await service.saveAndNotify({
      fileName: "report.csv",
      data: "a,b,c",
    });

    expect(path).toBe("/home/test/Downloads/report.csv");
    expect(invoke).toHaveBeenCalledWith("save_report_file", expect.objectContaining({
      fileName: "report.csv",
    }));
    expect(mockDialog.open).toHaveBeenCalledWith(
      FileDownloadDialogComponent,
      expect.objectContaining({
        data: {
          fileName: "report.csv",
          filePath: "/home/test/Downloads/report.csv",
          canOpenFolder: true,
        },
      }),
    );
  });

  it("triggers browser download when isTauri is false", async () => {
    jest.mocked(isTauri).mockReturnValue(false);

    const path = await service.saveAndNotify({
      fileName: "report.csv",
      data: "col1,col2\nval1,val2",
    });

    expect(path).toBe("Downloads (browser default)");
    expect(invoke).not.toHaveBeenCalled();
    expect(mockDialog.open).toHaveBeenCalledWith(
      FileDownloadDialogComponent,
      expect.objectContaining({
        data: {
          fileName: "report.csv",
          filePath: "Downloads (browser default)",
          canOpenFolder: false,
        },
      }),
    );
  });
});
