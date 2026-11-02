import assert from "node:assert/strict";
import { once } from "node:events";
import { AddressInfo } from "node:net";
import { test } from "node:test";

import {
  createApp,
  LEGACY_INVOICE_PATHS,
  DI_V112_SUBMIT_PATHS,
  DI_V112_VALIDATE_PATHS,
} from "./app.js";

test("returns legacy success envelope for any body on legacy paths", async () => {
  const server = createApp().listen(0, "127.0.0.1");
  await once(server, "listening");
  const { port } = server.address() as AddressInfo;

  try {
    for (const path of LEGACY_INVOICE_PATHS) {
      const reply = await fetch(`http://127.0.0.1:${port}${path}`, {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ anything: "goes" }),
      });
      const body = (await reply.json()) as Record<string, unknown>;

      assert.equal(reply.status, 200);
      assert.equal(body.$id, "1");
      assert.equal(body.version, "1.0");
      assert.equal(body.statusCode, 200);
      assert.equal(body.errorMessage, "");
      assert.match(String(body.result), /^\d{6}[A-Z]{4}\d{10}$/);
      assert.deepEqual(body.errors, { $id: "2", $values: [] });
    }
  } finally {
    server.closeAllConnections();
    server.close();
  }
});

test("returns DI v1.12 success envelope on v1.12 submit and validate paths", async () => {
  const server = createApp().listen(0, "127.0.0.1");
  await once(server, "listening");
  const { port } = server.address() as AddressInfo;

  try {
    const paths = [...DI_V112_SUBMIT_PATHS, ...DI_V112_VALIDATE_PATHS];
    for (const path of paths) {
      const reply = await fetch(`http://127.0.0.1:${port}${path}`, {
        method: "POST",
        headers: {
          "content-type": "application/json",
          authorization: "Bearer test-token",
        },
        body: JSON.stringify({
          invoiceType: "Sale Invoice",
          invoiceDate: "2026-11-02",
          items: [
            { itemSNo: 1, hsCode: "1101.00.10", quantity: 2 },
            { itemSNo: 2, hsCode: "1001.10.00", quantity: 1 },
          ],
        }),
      });
      const body = (await reply.json()) as any;

      assert.equal(reply.status, 200);
      assert.match(body.invoiceNumber, /^FBR-\d{12}$/);
      assert.equal(body.validationResponse.statusCode, "00");
      assert.equal(body.validationResponse.status, "Valid");
      assert.equal(body.invoiceStatuses.length, 2);
      assert.equal(body.invoiceStatuses[0].itemSNo, 1);
      assert.equal(body.invoiceStatuses[0].statusCode, "00");
      assert.equal(body.invoiceStatuses[1].itemSNo, 2);
      assert.equal(body.invoiceStatuses[1].statusCode, "00");
    }
  } finally {
    server.closeAllConnections();
    server.close();
  }
});

test("simulates DI v1.12 REJECTED and MIXED scenarios", async () => {
  const server = createApp().listen(0, "127.0.0.1");
  await once(server, "listening");
  const { port } = server.address() as AddressInfo;

  try {
    // REJECTED scenario
    const rejectReply = await fetch(
      `http://127.0.0.1:${port}/di_data/v1/di/postinvoicedata_sb`,
      {
        method: "POST",
        headers: {
          "content-type": "application/json",
          authorization: "Bearer test-token",
        },
        body: JSON.stringify({
          scenarioId: "REJECTED",
          items: [{ itemSNo: 1 }],
        }),
      }
    );
    const rejectBody = (await rejectReply.json()) as any;
    assert.equal(rejectReply.status, 200);
    assert.equal(rejectBody.invoiceNumber, "");
    assert.equal(rejectBody.validationResponse.statusCode, "01");
    assert.equal(rejectBody.validationResponse.status, "Invalid");

    // MIXED scenario
    const mixedReply = await fetch(
      `http://127.0.0.1:${port}/di_data/v1/di/postinvoicedata_sb`,
      {
        method: "POST",
        headers: {
          "content-type": "application/json",
          authorization: "Bearer test-token",
        },
        body: JSON.stringify({
          scenarioId: "MIXED",
          items: [{ itemSNo: 1 }, { itemSNo: 2 }],
        }),
      }
    );
    const mixedBody = (await mixedReply.json()) as any;
    assert.equal(mixedReply.status, 200);
    assert.match(mixedBody.invoiceNumber, /^FBR-\d{12}$/);
    assert.equal(mixedBody.invoiceStatuses[0].statusCode, "00");
    assert.equal(mixedBody.invoiceStatuses[1].statusCode, "01");

    // Unauthorized scenario (missing Bearer token)
    const unauthReply = await fetch(
      `http://127.0.0.1:${port}/di_data/v1/di/postinvoicedata_sb`,
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ items: [{ itemSNo: 1 }] }),
      }
    );
    assert.equal(unauthReply.status, 401);
  } finally {
    server.closeAllConnections();
    server.close();
  }
});
