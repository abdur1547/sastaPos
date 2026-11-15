import { TestBed } from "@angular/core/testing";

import { DatabaseService } from "../database/database.service";
import { AuthenticatedUser, PasswordHashOutput } from "./auth.model";
import { LocalAuthRepository } from "./local-auth.repository";

describe("LocalAuthRepository", () => {
  const database = {
    execute: jest.fn(),
    getOptional: jest.fn(),
    getAll: jest.fn(),
  };
  let repository: LocalAuthRepository;

  const user: AuthenticatedUser = {
    id: "user-123",
    name: "Ahmad",
    email: "ahmad@store.pk",
    role: "OWNER",
    status: "ACTIVE",
    storeId: "store-456",
  };

  const hashOutput: PasswordHashOutput = {
    salt: "random_salt_16_bytes",
    hash: "$argon2id$v=19$m=19456,t=2,p=1$...",
    algorithm: "argon2id",
  };

  beforeEach(() => {
    jest.resetAllMocks();
    TestBed.configureTestingModule({
      providers: [
        LocalAuthRepository,
        { provide: DatabaseService, useValue: database },
      ],
    });
    repository = TestBed.inject(LocalAuthRepository);
  });

  it("saves credential safely into local SQLite", async () => {
    database.execute.mockResolvedValue({ rows: [] });

    await repository.saveCredential(user, hashOutput);

    expect(database.execute).toHaveBeenCalledWith(
      expect.stringContaining("INSERT OR REPLACE INTO local_auth_credentials"),
      expect.arrayContaining([
        user.id,
        "ahmad@store.pk",
        hashOutput.salt,
        hashOutput.hash,
        "argon2id",
        user.id,
        user.name,
        user.role,
        user.status,
        user.storeId,
        expect.any(String),
      ]),
    );
  });

  it("finds credential by email (case-insensitive)", async () => {
    database.getOptional.mockResolvedValue({
      id: "user-123",
      email: "ahmad@store.pk",
      salt: "salt_abc",
      password_hash: "hash_xyz",
      algorithm: "argon2id",
      user_id: "user-123",
      name: "Ahmad",
      role: "OWNER",
      status: "ACTIVE",
      store_id: "store-456",
      last_authenticated_at: "2026-11-15T12:00:00Z",
    });

    const result = await repository.findByEmail("AHMAD@STORE.PK");

    expect(database.getOptional).toHaveBeenCalledWith(
      expect.stringContaining("SELECT * FROM local_auth_credentials WHERE lower(email) = lower(?)"),
      ["AHMAD@STORE.PK"],
    );
    expect(result).toEqual({
      id: "user-123",
      email: "ahmad@store.pk",
      salt: "salt_abc",
      passwordHash: "hash_xyz",
      algorithm: "argon2id",
      userId: "user-123",
      name: "Ahmad",
      role: "OWNER",
      status: "ACTIVE",
      storeId: "store-456",
      lastAuthenticatedAt: "2026-11-15T12:00:00Z",
    });
  });

  it("returns null if email not found in local credentials", async () => {
    database.getOptional.mockResolvedValue(null);

    const result = await repository.findByEmail("unknown@store.pk");

    expect(result).toBeNull();
  });

  it("updates last authenticated timestamp", async () => {
    database.execute.mockResolvedValue({ rows: [] });

    await repository.updateLastAuthenticated("ahmad@store.pk");

    expect(database.execute).toHaveBeenCalledWith(
      expect.stringContaining("UPDATE local_auth_credentials SET last_authenticated_at = ? WHERE lower(email) = lower(?)"),
      [expect.any(String), "ahmad@store.pk"],
    );
  });

  it("counts stored local credentials", async () => {
    database.getOptional.mockResolvedValue({ count: 3 });

    const count = await repository.count();

    expect(count).toBe(3);
  });
});
