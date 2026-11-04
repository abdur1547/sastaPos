import { ComponentFixture, TestBed } from "@angular/core/testing";
import { signal } from "@angular/core";
import { OnlineIndicatorComponent } from "./online-indicator.component";
import { OnlineService } from "../../../core/network/online.service";

describe("OnlineIndicatorComponent", () => {
  let fixture: ComponentFixture<OnlineIndicatorComponent>;

  const onlineSignal = signal(true);
  const checkingSignal = signal(false);
  const backendOnlineSignal = signal(true);
  const powersyncOnlineSignal = signal(true);
  const lastCheckedSignal = signal<Date | null>(
    new Date("2026-11-04T12:00:00Z"),
  );
  const checkOnlineMock = jest.fn();

  beforeEach(async () => {
    onlineSignal.set(true);
    checkingSignal.set(false);
    backendOnlineSignal.set(true);
    powersyncOnlineSignal.set(true);
    lastCheckedSignal.set(new Date("2026-11-04T12:00:00Z"));
    checkOnlineMock.mockReset();

    await TestBed.configureTestingModule({
      imports: [OnlineIndicatorComponent],
      providers: [
        {
          provide: OnlineService,
          useValue: {
            online: onlineSignal,
            checking: checkingSignal,
            backendOnline: backendOnlineSignal,
            powersyncOnline: powersyncOnlineSignal,
            lastChecked: lastCheckedSignal,
            checkOnline: checkOnlineMock,
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(OnlineIndicatorComponent);
    fixture.detectChanges();
  });

  it("renders online state with green badge and appropriate text", () => {
    const button: HTMLButtonElement =
      fixture.nativeElement.querySelector("button");
    expect(button.classList.contains("is-online")).toBe(true);
    expect(button.classList.contains("is-offline")).toBe(false);
    expect(button.textContent).toContain("Online");
    expect(button.getAttribute("aria-label")).toContain("System online");
  });

  it("renders offline state with red badge and specific error details", () => {
    onlineSignal.set(false);
    backendOnlineSignal.set(false);
    powersyncOnlineSignal.set(true);
    fixture.detectChanges();

    const button: HTMLButtonElement =
      fixture.nativeElement.querySelector("button");
    expect(button.classList.contains("is-online")).toBe(false);
    expect(button.classList.contains("is-offline")).toBe(true);
    expect(button.textContent).toContain("Offline");
    expect(button.getAttribute("aria-label")).toContain("Backend unreachable");
  });

  it("renders spinner when checking", () => {
    checkingSignal.set(true);
    fixture.detectChanges();

    const spinner = fixture.nativeElement.querySelector(".status-spinner");
    expect(spinner).not.toBeNull();
  });

  it("triggers checkOnline on click", () => {
    const button: HTMLButtonElement =
      fixture.nativeElement.querySelector("button");
    button.click();
    expect(checkOnlineMock).toHaveBeenCalledTimes(1);
  });
});
