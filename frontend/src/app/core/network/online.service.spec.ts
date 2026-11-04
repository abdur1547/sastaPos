import { TestBed } from "@angular/core/testing";
import { OnlineService } from "./online.service";

describe("OnlineService", () => {
  let service: OnlineService;
  const originalFetch = global.fetch;

  beforeEach(() => {
    jest.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [OnlineService],
    });
  });

  afterEach(() => {
    if (service) {
      service.stopPolling();
    }
    global.fetch = originalFetch;
    jest.useRealTimers();
    jest.restoreAllMocks();
  });

  it("should be created and report online when backend and powersync are reachable", async () => {
    global.fetch = jest.fn().mockImplementation((url: string) => {
      if (url.includes("/probes/liveness")) {
        return Promise.resolve({ ok: true, status: 200 } as Response);
      }
      return Promise.resolve({ ok: true, status: 200 } as Response);
    });

    service = TestBed.inject(OnlineService);
    const online = await service.checkOnline();

    expect(online).toBe(true);
    expect(service.online()).toBe(true);
    expect(service.backendOnline()).toBe(true);
    expect(service.powersyncOnline()).toBe(true);
    expect(service.lastChecked()).not.toBeNull();
  });

  it("reports offline when backend is unreachable", async () => {
    global.fetch = jest.fn().mockImplementation((url: string) => {
      if (url.includes("/probes/liveness")) {
        return Promise.resolve({ ok: true, status: 200 } as Response);
      }
      return Promise.reject(new Error("Failed to fetch"));
    });

    service = TestBed.inject(OnlineService);
    const online = await service.checkOnline();

    expect(online).toBe(false);
    expect(service.online()).toBe(false);
    expect(service.backendOnline()).toBe(false);
    expect(service.powersyncOnline()).toBe(true);
  });

  it("reports offline when PowerSync is unreachable", async () => {
    global.fetch = jest.fn().mockImplementation((url: string) => {
      if (url.includes("/probes/liveness")) {
        return Promise.reject(new Error("PowerSync down"));
      }
      return Promise.resolve({ ok: true, status: 200 } as Response);
    });

    service = TestBed.inject(OnlineService);
    const online = await service.checkOnline();

    expect(online).toBe(false);
    expect(service.online()).toBe(false);
    expect(service.backendOnline()).toBe(true);
    expect(service.powersyncOnline()).toBe(false);
  });

  it("reports offline immediately when navigator.onLine is false without fetching", async () => {
    const fetchMock = jest.fn();
    global.fetch = fetchMock;

    jest.spyOn(navigator, "onLine", "get").mockReturnValue(false);

    service = TestBed.inject(OnlineService);
    const online = await service.checkOnline();

    expect(online).toBe(false);
    expect(service.online()).toBe(false);
    expect(service.backendOnline()).toBe(false);
    expect(service.powersyncOnline()).toBe(false);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("periodically polls according to pollIntervalMs", async () => {
    const fetchMock = jest
      .fn()
      .mockResolvedValue({ ok: true, status: 200 } as Response);
    global.fetch = fetchMock;

    service = TestBed.inject(OnlineService);
    service.startPolling();
    fetchMock.mockClear();

    // Advance timers by pollIntervalMs
    jest.advanceTimersByTime(service.pollIntervalMs);
    await Promise.resolve();

    expect(fetchMock).toHaveBeenCalled();
  });

  it("requireOnline throws when offline and does not throw when online", () => {
    service = TestBed.inject(OnlineService);

    service.online.set(true);
    expect(() => service.requireOnline()).not.toThrow();

    service.online.set(false);
    expect(() => service.requireOnline()).toThrow(
      "Store setup requires an internet connection. Reconnect to continue; nothing is queued offline.",
    );
  });
});
