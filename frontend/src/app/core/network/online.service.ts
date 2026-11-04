import { Injectable, NgZone, OnDestroy, inject, signal } from "@angular/core";
import { environment } from "../../../environments/environment";

interface GlobalWithProcess {
  process?: {
    env?: Record<string, string | undefined>;
  };
}

const isTestEnv =
  typeof (globalThis as unknown as GlobalWithProcess).process !== "undefined" &&
  ((globalThis as unknown as GlobalWithProcess).process?.env?.["NODE_ENV"] ===
    "test" ||
    (globalThis as unknown as GlobalWithProcess).process?.env?.[
      "JEST_WORKER_ID"
    ] !== undefined);

@Injectable({ providedIn: "root" })
export class OnlineService implements OnDestroy {
  readonly online = signal<boolean>(
    typeof navigator !== "undefined" ? navigator.onLine : true,
  );
  readonly backendOnline = signal<boolean>(true);
  readonly powersyncOnline = signal<boolean>(true);
  readonly checking = signal<boolean>(false);
  readonly lastChecked = signal<Date | null>(null);

  readonly pollIntervalMs: number =
    (environment as { onlinePollIntervalMs?: number }).onlinePollIntervalMs ??
    300_000;
  readonly apiBaseUrl: string = environment.apiBaseUrl;
  readonly powersyncEndpoint: string =
    (environment as { powersyncEndpoint?: string }).powersyncEndpoint ??
    "http://localhost:8081";

  private pollTimer: ReturnType<typeof setInterval> | null = null;
  private readonly ngZone = inject(NgZone);

  private readonly handleOnline = (): void => {
    void this.checkOnline();
  };

  private readonly handleOffline = (): void => {
    this.online.set(false);
    this.backendOnline.set(false);
    this.powersyncOnline.set(false);
    this.lastChecked.set(new Date());
  };

  constructor() {
    if (typeof window !== "undefined") {
      window.addEventListener("online", this.handleOnline);
      window.addEventListener("offline", this.handleOffline);

      if (!isTestEnv) {
        this.startPolling();
        void this.checkOnline();
      }
    }
  }

  ngOnDestroy(): void {
    this.stopPolling();
    if (typeof window !== "undefined") {
      window.removeEventListener("online", this.handleOnline);
      window.removeEventListener("offline", this.handleOffline);
    }
  }

  startPolling(): void {
    this.stopPolling();
    if (this.pollIntervalMs <= 0) return;

    this.ngZone.runOutsideAngular(() => {
      this.pollTimer = setInterval(() => {
        void this.checkOnline();
      }, this.pollIntervalMs);

      if (
        typeof this.pollTimer === "object" &&
        this.pollTimer !== null &&
        "unref" in this.pollTimer
      ) {
        (this.pollTimer as { unref(): void }).unref();
      }
    });
  }

  stopPolling(): void {
    if (this.pollTimer !== null) {
      clearInterval(this.pollTimer);
      this.pollTimer = null;
    }
  }

  async checkBackend(timeoutMs = 5000): Promise<boolean> {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      const res = await fetch(`${this.apiBaseUrl}/`, {
        method: "GET",
        signal: controller.signal,
        cache: "no-store",
      });
      return res.ok;
    } catch {
      return false;
    } finally {
      clearTimeout(timer);
    }
  }

  async checkPowerSync(timeoutMs = 5000): Promise<boolean> {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      const res = await fetch(`${this.powersyncEndpoint}/probes/liveness`, {
        method: "GET",
        signal: controller.signal,
        cache: "no-store",
      });
      return res.ok;
    } catch {
      return false;
    } finally {
      clearTimeout(timer);
    }
  }

  async checkOnline(): Promise<boolean> {
    if (typeof navigator !== "undefined" && !navigator.onLine) {
      this.backendOnline.set(false);
      this.powersyncOnline.set(false);
      this.online.set(false);
      this.lastChecked.set(new Date());
      return false;
    }

    this.checking.set(true);
    try {
      const [backendUp, powersyncUp] = await Promise.all([
        this.checkBackend(),
        this.checkPowerSync(),
      ]);

      this.backendOnline.set(backendUp);
      this.powersyncOnline.set(powersyncUp);

      const isOnline = backendUp && powersyncUp;
      this.online.set(isOnline);
      this.lastChecked.set(new Date());
      return isOnline;
    } finally {
      this.checking.set(false);
    }
  }

  requireOnline(): void {
    if (!this.online()) {
      throw new Error(
        "Store setup requires an internet connection. Reconnect to continue; nothing is queued offline.",
      );
    }
  }
}
