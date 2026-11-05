import { ComponentFixture, TestBed } from "@angular/core/testing";
import { MAT_DIALOG_DATA, MatDialogRef } from "@angular/material/dialog";
import { invoke, isTauri } from "@tauri-apps/api/core";

import {
  FileDownloadDialogComponent,
  FileDownloadDialogData,
} from "./file-download-dialog.component";

jest.mock("@tauri-apps/api/core", () => ({
  invoke: jest.fn(),
  isTauri: jest.fn(),
}));

describe("FileDownloadDialogComponent", () => {
  let fixture: ComponentFixture<FileDownloadDialogComponent>;
  const mockDialogRef = { close: jest.fn() };
  const mockData: FileDownloadDialogData = {
    fileName: "sales-report.pdf",
    filePath: "/home/user/Downloads/sales-report.pdf",
    canOpenFolder: true,
  };

  beforeEach(async () => {
    jest.clearAllMocks();
    jest.mocked(isTauri).mockReturnValue(true);

    await TestBed.configureTestingModule({
      imports: [FileDownloadDialogComponent],
      providers: [
        { provide: MatDialogRef, useValue: mockDialogRef },
        { provide: MAT_DIALOG_DATA, useValue: mockData },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(FileDownloadDialogComponent);
    fixture.detectChanges();
  });

  it("renders file details and calls open_file_folder when clicked", async () => {
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.textContent).toContain("sales-report.pdf");
    expect(compiled.textContent).toContain("/home/user/Downloads/sales-report.pdf");

    const openBtn = compiled.querySelector(".open-btn") as HTMLButtonElement;
    expect(openBtn).toBeTruthy();
    openBtn.click();

    expect(invoke).toHaveBeenCalledWith("open_file_folder", {
      filePath: "/home/user/Downloads/sales-report.pdf",
    });
  });

  it("closes when close button is clicked", () => {
    const compiled = fixture.nativeElement as HTMLElement;
    const closeBtn = compiled.querySelector(
      "button[mat-stroked-button]",
    ) as HTMLButtonElement;
    closeBtn.click();
    expect(mockDialogRef.close).toHaveBeenCalled();
  });
});
