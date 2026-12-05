import { signal } from "@angular/core";
import { TestBed } from "@angular/core/testing";
import { Subject, firstValueFrom } from "rxjs";

import { AuthService } from "../../core/auth/auth.service";
import { DatabaseService } from "../../core/database/database.service";
import { FbrRegistrationService } from "./fbr-registration.service";

jest.mock("../../core/powersync/powersync.service", () => ({
  PowerSyncService: class PowerSyncService {},
}));

const STORE_ID = "8f2fcf9e-44f8-45fc-a319-761910940071";

describe("FbrRegistrationService", () => {
  let rows: Subject<readonly Record<string, unknown>[]>;
  let watch: jest.Mock;
  let user: ReturnType<typeof signal<{ storeId: string | null } | null>>;

  function create(): FbrRegistrationService {
    rows = new Subject();
    watch = jest.fn(() => rows.asObservable());
    user = signal<{ storeId: string | null } | null>({ storeId: STORE_ID });
    TestBed.configureTestingModule({
      providers: [
        { provide: DatabaseService, useValue: { watch } },
        { provide: AuthService, useValue: { user } },
      ],
    });
    const service = TestBed.inject(FbrRegistrationService);
    TestBed.tick();
    return service;
  }

  it("is not registered until the store row says so", () => {
    const service = create();
    expect(service.registered()).toBe(false);

    rows.next([{ fbr_registered: 0 }]);
    expect(service.registered()).toBe(false);

    rows.next([{ fbr_registered: 1 }]);
    expect(service.registered()).toBe(true);
    expect(watch).toHaveBeenCalledWith(
      "SELECT fbr_registered FROM stores WHERE id = ?",
      [STORE_ID],
    );
  });

  it("treats a missing store row as not registered", async () => {
    const service = create();
    const known = firstValueFrom(service.whenKnown());

    rows.next([]);

    await expect(known).resolves.toBe(false);
  });

  it("resolves whenKnown once the registration has been read", async () => {
    const service = create();
    const known = firstValueFrom(service.whenKnown());

    rows.next([{ fbr_registered: 1 }]);

    await expect(known).resolves.toBe(true);
  });
});
