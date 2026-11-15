import { Injectable, computed, inject, signal } from "@angular/core";
import { Router } from "@angular/router";
import { firstValueFrom } from "rxjs";

import { ApiError } from "../http/api-error.model";
import { OnlineService } from "../network/online.service";
import { AuthApiService } from "./auth-api.service";
import { AuthSessionGateway } from "./auth-session.gateway";
import { LocalAuthRepository } from "./local-auth.repository";
import {
  AuthenticatedUser,
  AuthResponse,
  AuthSession,
  LoginRequest,
  SignupRequest,
} from "./auth.model";

export type SessionNotice = "expired" | null;

const MAX_TIMER_MS = 2_147_483_647;

/**
 * Owns authentication state. Tokens live only in the Rust credential store;
 * Angular keeps the non-secret session metadata in a signal.
 */
@Injectable({ providedIn: "root" })
export class AuthService {
  private readonly api = inject(AuthApiService);
  private readonly gateway = inject(AuthSessionGateway);
  private readonly localAuth = inject(LocalAuthRepository);
  private readonly online = inject(OnlineService);
  private readonly router = inject(Router);

  private readonly sessionState = signal<AuthSession | null>(null);
  private readonly noticeState = signal<SessionNotice>(null);
  private expiryTimer: ReturnType<typeof setTimeout> | null = null;

  readonly session = this.sessionState.asReadonly();
  readonly user = computed(() => this.sessionState()?.user ?? null);
  readonly isAuthenticated = computed(() => this.sessionState() !== null);
  readonly notice = this.noticeState.asReadonly();

  /** Restores a locally stored session on startup; works fully offline. */
  async restoreSession(): Promise<void> {
    try {
      const restored = await this.gateway.restore();
      if (restored.state === "valid") {
        this.setSession(restored.session);
        // Refresh claims on startup when online so store_id and user status are up-to-date
        if (!restored.session.isOffline && this.online.online()) {
          this.refreshToken().catch(() => undefined);
        }
      } else if (restored.state === "expired") {
        this.noticeState.set("expired");
      }
    } catch (error) {
      console.error("[Auth] failed to restore session", error);
    }
  }

  async login(request: LoginRequest): Promise<void> {
    const isOnline = this.online.online();
    if (isOnline) {
      try {
        const response = await firstValueFrom(this.api.login(request));
        await this.establishSession(response);
        await this.provisionLocalCredential(response.user, request.password);
        return;
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) {
          throw error;
        }
        console.warn("[Auth] online login failed, trying offline", error);
      }
    }

    await this.loginOffline(request);
  }

  async signup(request: SignupRequest): Promise<void> {
    const response = await firstValueFrom(this.api.signup(request));
    await this.establishSession(response);
    await this.provisionLocalCredential(response.user, request.password);
  }

  private async loginOffline(request: LoginRequest): Promise<void> {
    const local = await this.localAuth.findByEmail(request.email);
    if (!local) {
      throw new ApiError(
        "network",
        0,
        "You are offline and no local account exists on this device yet. Please connect to the internet to sign in for the first time.",
        "OFFLINE_NO_ACCOUNT",
      );
    }

    const isValid = await this.gateway
      .verifyPassword(request.password, local.passwordHash)
      .catch(() => false);

    if (!isValid) {
      throw new ApiError(
        "unauthorized",
        401,
        "Invalid email or password",
        "INVALID_CREDENTIALS",
      );
    }

    const user: AuthenticatedUser = {
      id: local.userId,
      name: local.name,
      email: local.email,
      role: local.role,
      status: local.status,
      storeId: local.storeId,
    };

    try {
      const session = await this.gateway.saveOffline({ user });
      this.noticeState.set(null);
      this.setSession(session);
      await this.localAuth
        .updateLastAuthenticated(request.email)
        .catch(() => undefined);
    } catch (error) {
      console.error("[Auth] failed to establish offline session", error);
      throw new ApiError(
        "unknown",
        0,
        "Verified credentials, but could not establish offline session on this device.",
      );
    }
  }

  private async provisionLocalCredential(
    user: AuthenticatedUser,
    password?: string,
  ): Promise<void> {
    if (!password) return;
    try {
      const hashOutput = await this.gateway.hashPassword(password);
      await this.localAuth.saveCredential(user, hashOutput);
    } catch (error) {
      console.error("[Auth] failed to save local credentials", error);
    }
  }

  /** Clears credentials only; local sales and the sync database are untouched. */
  async logout(): Promise<void> {
    if (this.isAuthenticated()) {
      // Best effort: the server only needs to know, offline logout must still work.
      await firstValueFrom(this.api.logout()).catch(() => undefined);
    }
    await this.endSession(null);
  }

  /** Called when the session expires locally or the server rejects it. */
  async expireSession(): Promise<void> {
    if (this.isAuthenticated()) {
      await this.endSession("expired");
    }
  }

  clearNotice(): void {
    this.noticeState.set(null);
  }

  async refreshUser(): Promise<void> {
    await this.updateUser(await firstValueFrom(this.api.getCurrentUser()));
  }

  async refreshToken(): Promise<void> {
    await this.establishSession(await firstValueFrom(this.api.refresh()));
  }

  async updateUser(
    user: AuthenticatedUser,
    tokens?: { accessToken: string; expiresIn: number },
  ): Promise<void> {
    const session = this.session();
    const accessToken =
      tokens?.accessToken ?? (await this.gateway.getAccessToken());
    const expiresIn =
      tokens?.expiresIn ??
      (session ? Math.floor((session.expiresAt - Date.now()) / 1000) : 0);
    if (
      !session ||
      (!session.isOffline && (!accessToken || session.expiresAt <= Date.now()))
    ) {
      throw new Error("Your session expired. Sign in again to continue setup.");
    }
    try {
      if (accessToken && expiresIn > 0) {
        const updated = await this.gateway.save({
          accessToken,
          expiresIn,
          user,
        });
        this.setSession(updated);
      } else {
        const updated = await this.gateway.saveOffline({ user });
        this.setSession(updated);
      }
    } catch (error) {
      console.error("[Auth] failed to update stored user", error);
      throw new ApiError(
        "unknown",
        0,
        "Your store is saved, but the updated session could not be stored securely. Retry to continue.",
      );
    }
  }

  private async establishSession(response: AuthResponse): Promise<void> {
    try {
      const session = await this.gateway.save({
        accessToken: response.accessToken,
        expiresIn: response.expiresIn,
        user: response.user,
      });
      this.noticeState.set(null);
      this.setSession(session);
    } catch (error) {
      console.error("[Auth] failed to store session", error);
      throw new ApiError(
        "unknown",
        0,
        "Signed in, but the session could not be stored securely on this device.",
      );
    }
  }

  private async endSession(notice: SessionNotice): Promise<void> {
    this.clearTimer();
    this.sessionState.set(null);
    this.noticeState.set(notice);
    await this.gateway
      .clear()
      .catch((error: unknown) =>
        console.error("[Auth] failed to clear session", error),
      );
    await this.router.navigate(["/auth/login"]);
  }

  private setSession(session: AuthSession): void {
    this.clearTimer();
    this.sessionState.set(session);
    if (session.isOffline) {
      return;
    }
    const remaining = session.expiresAt - Date.now();
    this.expiryTimer = setTimeout(
      () => {
        if (this.online.online()) {
          this.refreshToken().catch(() => void this.expireSession());
        } else {
          this.sessionState.set({ ...session, isOffline: true });
        }
      },
      Math.min(Math.max(remaining, 0), MAX_TIMER_MS),
    );
  }

  private clearTimer(): void {
    if (this.expiryTimer !== null) {
      clearTimeout(this.expiryTimer);
      this.expiryTimer = null;
    }
  }
}
