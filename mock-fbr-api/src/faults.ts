/**
 * Failure modes the backend must survive. The backend cannot add headers to its FBR calls, so a
 * fault is armed through the control API (or MOCK_FBR_FAULT at startup) and applies to the next
 * `times` invoice calls. Curl users can also send `X-Mock-FBR-Fault: <mode>` on a single call.
 */
export const FAULT_MODES = [
  "none", // normal FBR behaviour (validation still applies)
  "unauthorized", // HTTP 401, as for a wrong or expired token
  "http500", // HTTP 500 "Contact Administrator"
  "reject", // HTTP 200, header-level Invalid with no invoice number
  "mixed", // HTTP 200, invoice number issued but some items Invalid (must become unknown)
  "malformed", // HTTP 200 with an HTML body (gateway page)
  "timeout", // read the request, never answer (client read timeout -> delivery unknown)
  "drop", // read the request, then reset the connection
  "slow", // answer normally after delayMs
] as const;

export type FaultMode = (typeof FAULT_MODES)[number];

export interface FaultState {
  mode: FaultMode;
  /** Calls left before returning to "none"; null means until cleared. */
  remaining: number | null;
  delayMs: number;
}

export function isFaultMode(value: unknown): value is FaultMode {
  return typeof value === "string" && (FAULT_MODES as readonly string[]).includes(value);
}

export class Faults {
  private state: FaultState = { mode: "none", remaining: null, delayMs: 20_000 };

  constructor(initial?: string) {
    if (initial) {
      if (!isFaultMode(initial)) throw new Error(`Unknown fault "${initial}". Use one of: ${FAULT_MODES.join(", ")}`);
      this.state.mode = initial;
    }
  }

  get current(): FaultState {
    return { ...this.state };
  }

  arm(mode: FaultMode, times: number | null, delayMs?: number): FaultState {
    this.state = {
      mode,
      remaining: mode === "none" ? null : times,
      delayMs: delayMs ?? this.state.delayMs,
    };
    return this.current;
  }

  /** Returns the mode for this call and counts it down. A per-request override is not counted. */
  take(override?: string): FaultMode {
    if (isFaultMode(override)) return override;
    const { mode, remaining } = this.state;
    if (mode !== "none" && remaining !== null) {
      this.state.remaining = remaining - 1;
      if (this.state.remaining <= 0) this.state = { ...this.state, mode: "none", remaining: null };
    }
    return mode;
  }
}
