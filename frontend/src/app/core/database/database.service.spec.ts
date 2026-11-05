import { TestBed } from "@angular/core/testing";

jest.mock("../powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

import { DatabaseService } from "./database.service";
import { PowerSyncService } from "../powersync/powersync.service";

describe("DatabaseService error logging", () => {
  let service: DatabaseService;
  const mockDb = {
    getAll: jest.fn(),
    getOptional: jest.fn(),
    get: jest.fn(),
    execute: jest.fn(),
    writeTransaction: jest.fn(),
  };

  beforeEach(() => {
    jest.resetAllMocks();
    TestBed.configureTestingModule({
      providers: [
        DatabaseService,
        {
          provide: PowerSyncService,
          useValue: { db: mockDb },
        },
      ],
    });
    service = TestBed.inject(DatabaseService);
  });

  it("logs console.error and throws when getAll fails", async () => {
    const consoleSpy = jest.spyOn(console, "error").mockImplementation();
    const error = new Error("Query syntax error");
    mockDb.getAll.mockRejectedValue(error);

    await expect(service.getAll("SELECT * FROM invalid")).rejects.toThrow(
      "Query syntax error",
    );
    expect(consoleSpy).toHaveBeenCalledWith("[DatabaseService] getAll failed:", {
      sql: "SELECT * FROM invalid",
      parameters: [],
      error,
    });
    consoleSpy.mockRestore();
  });

  it("logs console.error and throws when writeTransaction fails", async () => {
    const consoleSpy = jest.spyOn(console, "error").mockImplementation();
    const error = new Error("Lock timeout");
    mockDb.writeTransaction.mockRejectedValue(error);

    await expect(
      service.writeTransaction(async () => {
        /* noop */
      }),
    ).rejects.toThrow("Lock timeout");
    expect(consoleSpy).toHaveBeenCalledWith(
      "[DatabaseService] writeTransaction failed:",
      error,
    );
    consoleSpy.mockRestore();
  });
});
