import express, { Express, Request, Response } from "express";

import {
  buildSuccessResponse,
  buildDiV112SuccessResponse,
  buildDiV112RejectedResponse,
  buildDiV112MixedResponse,
} from "./response.js";

/** DI v1.12 submit paths (sandbox and production) */
export const DI_V112_SUBMIT_PATHS = [
  "/di_data/v1/di/postinvoicedata_sb",
  "/di_data/v1/di/postinvoicedata",
] as const;

/** DI v1.12 validate-only paths (sandbox and production) */
export const DI_V112_VALIDATE_PATHS = [
  "/di_data/v1/di/validateinvoicedata_sb",
  "/di_data/v1/di/validateinvoicedata",
] as const;

/** Legacy 2023 paths from historical specification */
export const LEGACY_INVOICE_PATHS = [
  "/DigitalInvoicing/v1/PostInvoiceData_v1",
  "/pdi/v1/api/DigitalInvoicing/PostInvoiceData_v1",
] as const;

export const INVOICE_PATHS = [
  ...LEGACY_INVOICE_PATHS,
  ...DI_V112_SUBMIT_PATHS,
  ...DI_V112_VALIDATE_PATHS,
] as const;

function handleDiV112Request(request: Request, response: Response): void {
  const authHeader = request.headers.authorization;
  const scenario =
    request.headers["x-mock-fbr-scenario"] ||
    request.body?.scenarioId;

  if (scenario === "UNAUTHORIZED" || (!authHeader && scenario !== "ANONYMOUS_OK")) {
    response.status(401).json({
      error: "Unauthorized",
      message: "Missing or invalid Bearer Authorization header",
    });
    return;
  }

  if (scenario === "HTTP_500") {
    response.status(500).json({
      error: "Internal Server Error",
      message: "FBR Gateway Simulated Internal Error",
    });
    return;
  }

  const items = Array.isArray(request.body?.items) ? request.body.items : [{ itemSNo: 1 }];

  if (scenario === "REJECTED") {
    response.status(200).json(
      buildDiV112RejectedResponse(
        "ERR_BUSINESS_VALIDATION",
        "Invoice rejected: invalid tax profile or PCT code",
        items
      )
    );
    return;
  }

  if (scenario === "MIXED") {
    response.status(200).json(buildDiV112MixedResponse(items));
    return;
  }

  // Default: DI v1.12 success
  response.status(200).json(buildDiV112SuccessResponse(items));
}

/** Dev-only mock of FBR Digital Invoicing API v1.12 and legacy endpoints. */
export function createApp(): Express {
  const app = express();
  app.use(express.json({ limit: "5mb" }));

  // Legacy endpoints
  app.post([...LEGACY_INVOICE_PATHS], (request, response) => {
    console.log(`[mock-fbr legacy] ${request.method} ${request.path}`);
    response.status(200).json(buildSuccessResponse());
  });

  // DI v1.12 endpoints (submit and validate)
  app.post([...DI_V112_SUBMIT_PATHS, ...DI_V112_VALIDATE_PATHS], (request, response) => {
    console.log(`[mock-fbr v1.12] ${request.method} ${request.path}`);
    handleDiV112Request(request, response);
  });

  return app;
}
