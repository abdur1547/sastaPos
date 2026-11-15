import { TestBed } from "@angular/core/testing";
import { Router } from "@angular/router";
import { of, throwError } from "rxjs";

import { ApiError } from "../http/api-error.model";
import { OnlineService } from "../network/online.service";
import { AuthApiService } from "./auth-api.service";
import { AuthSessionGateway } from "./auth-session.gateway";
import { AuthSession, AuthResponse } from "./auth.model";
import { AuthService } from "./auth.service";
import { LocalAuthRepository } from "./local-auth.repository";

const user = {
  id: "1",
  name: "Ann",
  email: "a@b.c",
  role: "CASHIER",
  status: "ACTIVE",
  storeId: "s",
} as const;
const session: AuthSession = { user, expiresAt: Date.now() + 60_000 };
const response: AuthResponse = {
  accessToken: "t",
  tokenType: "Bearer",
  expiresIn: 604800,
  user,
};

describe("AuthService", () => {
  const gateway = {
    save: jest.fn(),
    saveOffline: jest.fn(),
    restore: jest.fn(),
    getAccessToken: jest.fn(),
    clear: jest.fn(),
    hashPassword: jest.fn(),
    verifyPassword: jest.fn(),
  };
  const api = {
    login: jest.fn(),
    signup: jest.fn(),
    logout: jest.fn(),
    getCurrentUser: jest.fn(),
    refresh: jest.fn(),
  };
  const localAuth = {
    saveCredential: jest.fn(),
    findByEmail: jest.fn(),
    updateLastAuthenticated: jest.fn(),
    count: jest.fn(),
  };
  const online = {
    online: jest.fn(),
  };
  const router = { navigate: jest.fn() };
  let service: AuthService;

  beforeEach(() => {
    jest.resetAllMocks();
    gateway.clear.mockResolvedValue(undefined);
    gateway.hashPassword.mockResolvedValue({
      salt: "salt123",
      hash: "argon2id_hash",
      algorithm: "argon2id",
    });
    gateway.verifyPassword.mockResolvedValue(true);
    localAuth.saveCredential.mockResolvedValue(undefined);
    localAuth.updateLastAuthenticated.mockResolvedValue(undefined);
    online.online.mockReturnValue(true);
    router.navigate.mockResolvedValue(true);
    TestBed.configureTestingModule({
      providers: [
        { provide: AuthSessionGateway, useValue: gateway },
        { provide: AuthApiService, useValue: api },
        { provide: LocalAuthRepository, useValue: localAuth },
        { provide: OnlineService, useValue: online },
        { provide: Router, useValue: router },
      ],
    });
    service = TestBed.inject(AuthService);
  });

  it("restores a valid session offline", async () => {
    gateway.restore.mockResolvedValue({ state: "valid", session });
    await service.restoreSession();
    expect(service.isAuthenticated()).toBe(true);
  });

  it("flags an expired stored session", async () => {
    gateway.restore.mockResolvedValue({ state: "expired" });
    await service.restoreSession();
    expect(service.isAuthenticated()).toBe(false);
    expect(service.notice()).toBe("expired");
  });

  it("stores the session through Rust after login and caches local credentials safely", async () => {
    api.login.mockReturnValue(of(response));
    gateway.save.mockResolvedValue(session);
    await service.login({ email: "a@b.c", password: "pw" });
    expect(gateway.save).toHaveBeenCalledWith({
      accessToken: "t",
      expiresIn: 604800,
      user,
    });
    expect(gateway.hashPassword).toHaveBeenCalledWith("pw");
    expect(localAuth.saveCredential).toHaveBeenCalledWith(
      user,
      expect.objectContaining({ hash: "argon2id_hash", algorithm: "argon2id" }),
    );
    expect(service.user()).toEqual(user);
  });

  it("authenticates offline when network is unavailable using local credentials", async () => {
    online.online.mockReturnValue(false);
    localAuth.findByEmail.mockResolvedValue({
      id: "1",
      email: "a@b.c",
      salt: "salt123",
      passwordHash: "argon2id_hash",
      algorithm: "argon2id",
      userId: "1",
      name: "Ann",
      role: "CASHIER",
      status: "ACTIVE",
      storeId: "s",
      lastAuthenticatedAt: "2026-01-01",
    });
    gateway.verifyPassword.mockResolvedValue(true);
    const offlineSession: AuthSession = { user, expiresAt: Date.now() + 100000, isOffline: true };
    gateway.saveOffline.mockResolvedValue(offlineSession);

    await service.login({ email: "a@b.c", password: "pw" });

    expect(api.login).not.toHaveBeenCalled();
    expect(gateway.verifyPassword).toHaveBeenCalledWith("pw", "argon2id_hash");
    expect(gateway.saveOffline).toHaveBeenCalledWith({ user });
    expect(service.user()).toEqual(user);
    expect(service.session()?.isOffline).toBe(true);
  });

  it("rejects offline login when password does not match local hash", async () => {
    online.online.mockReturnValue(false);
    localAuth.findByEmail.mockResolvedValue({
      id: "1",
      email: "a@b.c",
      salt: "salt123",
      passwordHash: "argon2id_hash",
      algorithm: "argon2id",
      userId: "1",
      name: "Ann",
      role: "CASHIER",
      status: "ACTIVE",
      storeId: "s",
      lastAuthenticatedAt: "2026-01-01",
    });
    gateway.verifyPassword.mockResolvedValue(false);

    await expect(service.login({ email: "a@b.c", password: "wrong" })).rejects.toThrow(
      "Invalid email or password",
    );
    expect(service.isAuthenticated()).toBe(false);
  });

  it("rejects offline login if no local credential exists on the device", async () => {
    online.online.mockReturnValue(false);
    localAuth.findByEmail.mockResolvedValue(null);

    await expect(service.login({ email: "unknown@b.c", password: "pw" })).rejects.toThrow(
      /no local account exists on this device yet/i,
    );
    expect(service.isAuthenticated()).toBe(false);
  });

  it("falls back to offline login if online login fails with connection error", async () => {
    online.online.mockReturnValue(true);
    api.login.mockReturnValue(throwError(() => new ApiError("network", 0, "Network failure")));
    localAuth.findByEmail.mockResolvedValue({
      id: "1",
      email: "a@b.c",
      salt: "salt123",
      passwordHash: "argon2id_hash",
      algorithm: "argon2id",
      userId: "1",
      name: "Ann",
      role: "CASHIER",
      status: "ACTIVE",
      storeId: "s",
      lastAuthenticatedAt: "2026-01-01",
    });
    gateway.verifyPassword.mockResolvedValue(true);
    gateway.saveOffline.mockResolvedValue({ user, expiresAt: Date.now() + 100000, isOffline: true });

    await service.login({ email: "a@b.c", password: "pw" });

    expect(gateway.verifyPassword).toHaveBeenCalledWith("pw", "argon2id_hash");
    expect(service.isAuthenticated()).toBe(true);
  });

  it("logs out locally even when the API call fails", async () => {
    gateway.restore.mockResolvedValue({ state: "valid", session });
    await service.restoreSession();
    api.logout.mockReturnValue(throwError(() => new Error("offline")));
    await service.logout();
    expect(gateway.clear).toHaveBeenCalled();
    expect(service.isAuthenticated()).toBe(false);
    expect(router.navigate).toHaveBeenCalledWith(["/auth/login"]);
  });

  it("persists the store-associated user through Rust without extending token lifetime", async () => {
    gateway.restore.mockResolvedValue({ state: "valid", session });
    gateway.getAccessToken.mockResolvedValue("t");
    const updatedUser = { ...user, storeId: "new-store" };
    gateway.save.mockResolvedValue({ ...session, user: updatedUser });
    await service.restoreSession();
    await service.updateUser(updatedUser);
    expect(gateway.save).toHaveBeenCalledWith({
      accessToken: "t",
      expiresIn: expect.any(Number),
      user: updatedUser,
    });
    expect(gateway.save.mock.calls[0][0].expiresIn).toBeLessThanOrEqual(60);
    expect(service.user()?.storeId).toBe("new-store");
  });

  it("recovers the server-assigned owner role and store after interrupted store creation", async () => {
    gateway.restore.mockResolvedValue({
      state: "valid",
      session: { ...session, user: { ...user, storeId: null } },
    });
    gateway.getAccessToken.mockResolvedValue("t");
    const owner = { ...user, role: "OWNER", storeId: "new-store" } as const;
    api.getCurrentUser.mockReturnValue(of(owner));
    gateway.save.mockResolvedValue({ ...session, user: owner });
    await service.restoreSession();
    await service.refreshUser();
    expect(api.getCurrentUser).toHaveBeenCalledTimes(1);
    expect(service.user()).toEqual(owner);
    expect(gateway.save).toHaveBeenCalledWith(
      expect.objectContaining({ user: owner }),
    );
  });
});
