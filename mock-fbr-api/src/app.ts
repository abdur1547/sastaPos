import express, { Express, NextFunction, Request, Response } from "express";

import { ALL_PATHS, describePath, InvoiceRequest, InvoiceResponse } from "./contract.js";
import { Faults, FAULT_MODES, isFaultMode } from "./faults.js";
import { buildMixed, buildResponse, headerInvalid } from "./response.js";
import { validateInvoice } from "./validate.js";

export interface MockOptions {
  /** Fault armed at startup until cleared (MOCK_FBR_FAULT). */
  fault?: string;
  /** Extra latency on every invoice call, to exercise the receipt's FBR wait (MOCK_FBR_LATENCY_MS). */
  latencyMs?: number;
  /**
   * token -> seller NTN/CNIC (MOCK_FBR_TOKENS="tokenA=1234567,tokenB=7654321"). When set, unknown
   * tokens get 401 and a seller that does not own the token gets error 0401, as real FBR does.
   * When empty, any bearer token is accepted for any seller.
   */
  tokens?: Record<string, string>;
  log?: (line: string) => void;
}

export interface RecordedCall {
  at: string;
  path: string;
  fault: string;
  httpStatus: number;
  request: unknown;
  response: unknown;
  warnings: string[];
}

const MAX_RECORDED = 100;

export function parseTokens(value: string | undefined): Record<string, string> {
  const tokens: Record<string, string> = {};
  for (const pair of (value ?? "").split(",")) {
    const [token, seller] = pair.split("=").map((s) => s.trim());
    if (token && seller) tokens[token] = seller;
  }
  return tokens;
}

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

/** Dev-only stand-in for FBR Digital Invoicing API v1.12. Never point production at it. */
export function createApp(options: MockOptions = {}): Express {
  const faults = new Faults(options.fault);
  const tokens = options.tokens ?? {};
  const log = options.log ?? ((line: string) => console.log(line));
  const recorded: RecordedCall[] = [];

  const app = express();
  app.use(express.json({ limit: "5mb" }));

  // ---- Control API (not part of FBR) ----
  app.get("/__mock/state", (_req, res) => {
    res.json({ fault: faults.current, modes: FAULT_MODES, latencyMs: options.latencyMs ?? 0, tokensConfigured: Object.keys(tokens).length });
  });
  app.post("/__mock/fault", (req, res) => {
    const { mode, times, delayMs } = req.body ?? {};
    if (!isFaultMode(mode)) {
      res.status(400).json({ error: `mode must be one of: ${FAULT_MODES.join(", ")}` });
      return;
    }
    const count = times === undefined || times === null ? null : Number(times);
    if (count !== null && !(Number.isInteger(count) && count > 0)) {
      res.status(400).json({ error: "times must be a positive integer, or omitted for until cleared" });
      return;
    }
    const state = faults.arm(mode, count, typeof delayMs === "number" ? delayMs : undefined);
    log(`[mock-fbr] fault armed: ${JSON.stringify(state)}`);
    res.json(state);
  });
  app.delete("/__mock/fault", (_req, res) => {
    res.json(faults.arm("none", null));
  });
  app.get("/__mock/requests", (_req, res) => {
    res.json(recorded);
  });
  app.delete("/__mock/requests", (_req, res) => {
    recorded.length = 0;
    res.status(204).end();
  });

  // ---- FBR DI v1.12 ----
  app.post(ALL_PATHS, async (req: Request, res: Response) => {
    const { operation, environment } = describePath(req.path);
    const body: InvoiceRequest = req.body && typeof req.body === "object" ? req.body : {};
    const seller = typeof body.sellerNTNCNIC === "string" ? body.sellerNTNCNIC.trim() : "";
    const override = req.header("x-mock-fbr-fault");
    const fault = faults.take(override);
    const now = new Date();
    let warnings: string[] = [];

    const reply = (status: number, payload: InvoiceResponse | string | null) => {
      recorded.push({ at: now.toISOString(), path: req.path, fault, httpStatus: status, request: req.body, response: payload, warnings });
      if (recorded.length > MAX_RECORDED) recorded.shift();
      const summary =
        payload && typeof payload === "object"
          ? `${payload.validationResponse.status} ${payload.invoiceNumber ?? "(no invoice number)"} ${payload.validationResponse.errorCode ?? ""} ${payload.validationResponse.error}`.trim()
          : "";
      log(`[mock-fbr] ${operation}/${environment} seller=${seller || "?"} fault=${fault} -> ${status} ${summary}`);
      for (const warning of warnings) log(`[mock-fbr]   warning: ${warning}`);
      if (payload === null) res.status(status).end();
      else if (typeof payload === "string") res.status(status).type("html").send(payload);
      else res.status(status).json(payload);
    };

    if (options.latencyMs) await sleep(options.latencyMs);

    switch (fault) {
      case "timeout":
        log(`[mock-fbr] ${operation}/${environment} seller=${seller || "?"} fault=timeout -> holding the connection open`);
        return; // the client's read timeout fires; the socket closes when it gives up
      case "drop":
        log(`[mock-fbr] ${operation}/${environment} seller=${seller || "?"} fault=drop -> connection reset`);
        req.socket.destroy();
        return;
      case "slow":
        await sleep(faults.current.delayMs);
        break;
      case "unauthorized":
        return reply(401, null);
      case "http500":
        return reply(500, "<html><body><h1>500 Internal Server Error</h1></body></html>");
      case "malformed":
        return reply(200, "<html><body>The service is unavailable.</body></html>");
      case "reject":
        return reply(200, headerInvalid({ code: "0001", error: "Seller not registered for sales tax, please provide valid registration/NTN." }, now));
      case "mixed":
        return reply(200, buildMixed(Array.isArray(body.items) ? body.items.length : 2, seller, now));
    }

    // Auth: §4.1.6 lists 401 Unauthorized for a missing or unknown token.
    const auth = req.header("authorization") ?? "";
    const token = /^Bearer\s+(\S+)$/i.exec(auth)?.[1];
    const configured = Object.keys(tokens).length > 0;
    if (!token || (configured && !(token in tokens))) return reply(401, null);

    const result = validateInvoice(body, environment, configured ? tokens[token] : undefined);
    warnings = result.warnings;
    reply(200, buildResponse(operation, result, seller, now));
  });

  // Malformed JSON: FBR's exact answer is unknown; a 400 lets the backend show it as a client error.
  app.use((error: Error & { type?: string }, _req: Request, res: Response, next: NextFunction) => {
    if (error.type === "entity.parse.failed") {
      res.status(400).json({ error: "Bad Request", message: "Request body is not valid JSON" });
      return;
    }
    next(error);
  });

  return app;
}
