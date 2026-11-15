import { TestBed } from "@angular/core/testing";
import { HttpTestingController, provideHttpClientTesting } from "@angular/common/http/testing";
import { provideHttpClient } from "@angular/common/http";

import { DatabaseService } from "../../core/database/database.service";
import { OnlineService } from "../../core/network/online.service";
import { UserRepository } from "./user.repository";

describe("UserRepository", () => {
  let repository: UserRepository;
  let httpMock: HttpTestingController;

  const database = {
    getAll: jest.fn(),
    getOptional: jest.fn(),
  };

  const online = {
    online: jest.fn(),
  };

  beforeEach(() => {
    jest.resetAllMocks();
    online.online.mockReturnValue(true);

    TestBed.configureTestingModule({
      providers: [
        UserRepository,
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: DatabaseService, useValue: database },
        { provide: OnlineService, useValue: online },
      ],
    });

    repository = TestBed.inject(UserRepository);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it("lists users via HTTP API when online", async () => {
    const promise = repository.list();

    const req = httpMock.expectOne("http://localhost:8090/api/users");
    expect(req.request.method).toBe("GET");
    req.flush([
      {
        id: "u1",
        name: "Ali",
        email: "ali@store.pk",
        role: "CASHIER",
        status: "ACTIVE",
        lastLoginAt: null,
        store: "s1",
      },
    ]);

    const users = await promise;
    expect(users).toHaveLength(1);
    expect(users[0].name).toBe("Ali");
    expect(database.getAll).not.toHaveBeenCalled();
  });

  it("falls back to local SQLite database when offline", async () => {
    online.online.mockReturnValue(false);
    database.getAll.mockResolvedValue([
      {
        id: "u1",
        name: "Ali (Local)",
        email: "ali@store.pk",
        role: "CASHIER",
        status: "ACTIVE",
        last_login_at: null,
        store_id: "s1",
      },
    ]);

    const users = await repository.list();

    expect(users).toHaveLength(1);
    expect(users[0].name).toBe("Ali (Local)");
    expect(database.getAll).toHaveBeenCalledWith(
      expect.stringContaining("SELECT * FROM users"),
    );
  });

  it("falls back to local SQLite database when online request fails", async () => {
    online.online.mockReturnValue(true);
    database.getAll.mockResolvedValue([
      {
        id: "u2",
        name: "Bilal (Offline Fallback)",
        email: "bilal@store.pk",
        role: "OWNER",
        status: "ACTIVE",
        last_login_at: null,
        store_id: "s1",
      },
    ]);

    const promise = repository.list();

    const req = httpMock.expectOne("http://localhost:8090/api/users");
    req.error(new ProgressEvent("error"));

    const users = await promise;
    expect(users).toHaveLength(1);
    expect(users[0].name).toBe("Bilal (Offline Fallback)");
    expect(database.getAll).toHaveBeenCalled();
  });

  it("finds user by id from local SQLite when offline", async () => {
    online.online.mockReturnValue(false);
    database.getOptional.mockResolvedValue({
      id: "u1",
      name: "Ali",
      email: "ali@store.pk",
      role: "CASHIER",
      status: "ACTIVE",
      last_login_at: null,
      store_id: "s1",
    });

    const user = await repository.findById("u1");

    expect(user).not.toBeNull();
    expect(user?.name).toBe("Ali");
    expect(database.getOptional).toHaveBeenCalledWith(
      "SELECT * FROM users WHERE id = ?",
      ["u1"],
    );
  });
});
