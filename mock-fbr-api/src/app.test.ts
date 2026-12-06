import assert from "node:assert/strict";
import { once } from "node:events";
import { AddressInfo } from "node:net";
import { after, before, beforeEach, test } from "node:test";
import { Server } from "node:http";

import { createApp } from "./app.js";
import { PATHS } from "./contract.js";

let server: Server;
let base: string;

before(async () => {
  server = createApp({ log: () => {} }).listen(0, "127.0.0.1");
  await once(server, "listening");
  base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
});

after(() => {
  server.closeAllConnections();
  server.close();
});

beforeEach(async () => {
  await fetch(`${base}/__mock/fault`, { method: "DELETE" });
});

/** Shaped like the backend's FbrRequestMapper output for an SN026 retail sale. */
function invoice(overrides: Record<string, unknown> = {}, items?: Record<string, unknown>[]) {
  const item = {
    itemSNo: 1,
    hsCode: "1101.00.10",
    productDescription: "Flour 10kg",
    rate: "18%",
    uoM: "Pieces",
    quantity: 2.0,
    valueSalesExcludingST: 1000.0,
    salesTaxApplicable: 180.0,
    fixedNotifiedValueOrRetailPrice: 0.0,
    salesTaxWithheldAtSource: 0.0,
    extraTax: 0.0,
    furtherTax: 0.0,
    fedPayable: 0.0,
    discount: 0.0,
    saleType: "Goods at Standard Rate (default)",
    sroScheduleNo: "",
    sroItemSerialNo: "",
    totalValues: 1180.0,
  };
  return {
    invoiceType: "Sale Invoice",
    invoiceDate: "2026-12-06",
    sellerNTNCNIC: "7000007",
    sellerBusinessName: "Sasta Store",
    sellerProvince: "Punjab",
    sellerAddress: "Lahore",
    buyerBusinessName: "Walk-in Customer",
    buyerProvince: "Punjab",
    buyerAddress: "Lahore",
    buyerRegistrationType: "Unregistered",
    invoiceRefNo: "",
    scenarioId: "SN026",
    items: items ?? [item, { ...item, itemSNo: 2, valueSalesExcludingST: 500, salesTaxApplicable: 90, totalValues: 590 }],
    ...overrides,
  };
}

async function post(path: string, body: unknown, headers: Record<string, string> = {}) {
  const reply = await fetch(`${base}${path}`, {
    method: "POST",
    headers: { "content-type": "application/json", authorization: "Bearer dev-token", ...headers },
    body: JSON.stringify(body),
  });
  const text = await reply.text();
  let json: any = null;
  try {
    json = JSON.parse(text);
  } catch {}
  return { status: reply.status, text, json };
}

test("valid submit matches the v1.12 sample shape (§4.1.3)", async () => {
  const { status, json } = await post(PATHS.sandboxSubmit, invoice());
  assert.equal(status, 200);
  assert.match(json.invoiceNumber, /^7000007DI\d{13}$/);
  assert.match(json.dated, /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/);
  assert.equal(json.invoiceStatuses, undefined, "invoiceStatuses must be nested, not top level");
  assert.equal(json.validationResponse.statusCode, "00");
  assert.equal(json.validationResponse.status, "Valid");
  assert.deepEqual(json.validationResponse.invoiceStatuses, [
    { itemSNo: "1", statusCode: "00", status: "Valid", invoiceNo: `${json.invoiceNumber}-1`, errorCode: "", error: "" },
    { itemSNo: "2", statusCode: "00", status: "Valid", invoiceNo: `${json.invoiceNumber}-2`, errorCode: "", error: "" },
  ]);
});

test("valid validate-only issues no invoice numbers (§4.2.3)", async () => {
  const { status, json } = await post(PATHS.sandboxValidate, invoice());
  assert.equal(status, 200);
  assert.equal(json.invoiceNumber, undefined);
  assert.equal(json.validationResponse.errorCode, null);
  assert.equal(json.validationResponse.invoiceStatuses[0].invoiceNo, undefined);
  assert.equal(json.validationResponse.invoiceStatuses[0].statusCode, "00");
});

test("header error: statusCode 01, no invoice number, invoiceStatuses null (§4.1.4)", async () => {
  const { status, json } = await post(PATHS.sandboxSubmit, invoice({ invoiceType: 2 }));
  assert.equal(status, 200);
  assert.equal(json.invoiceNumber, undefined);
  assert.equal(json.validationResponse.statusCode, "01");
  assert.equal(json.validationResponse.status, "Invalid");
  assert.equal(json.validationResponse.errorCode, "0003");
  assert.equal(json.validationResponse.invoiceStatuses, null);
});

test("item error: top 00/Invalid, item 01 with null invoiceNo (§4.1.5)", async () => {
  const body = invoice();
  (body.items as any[])[1].rate = "";
  const { json } = await post(PATHS.sandboxSubmit, body);
  assert.equal(json.invoiceNumber, undefined);
  assert.equal(json.validationResponse.statusCode, "00");
  assert.equal(json.validationResponse.status, "Invalid");
  const [first, second] = json.validationResponse.invoiceStatuses;
  assert.equal(first.statusCode, "00");
  assert.equal(first.invoiceNo, null);
  assert.equal(second.statusCode, "01");
  assert.equal(second.invoiceNo, null);
  assert.equal(second.errorCode, "0046");
});

test("field checks use FBR error codes", async () => {
  const cases: Array<[Record<string, unknown>, string]> = [
    [{ invoiceDate: "06-12-2026" }, "0113"],
    [{ sellerNTNCNIC: "12345" }, "0108"],
    [{ buyerRegistrationType: "Registered" }, "0009"],
    [{ buyerRegistrationType: "Registered", buyerNTNCNIC: "12" }, "0002"],
    [{ buyerRegistrationType: "Registered", buyerNTNCNIC: "7000007" }, "0058"],
    [{ buyerRegistrationType: "Walk-in" }, "0053"],
    [{ invoiceType: "Debit Note" }, "0026"],
    [{ sellerProvince: "PB" }, "0073"],
  ];
  for (const [overrides, code] of cases) {
    const { json } = await post(PATHS.sandboxSubmit, invoice(overrides));
    assert.equal(json.validationResponse.errorCode, code, JSON.stringify(overrides));
  }

  const itemCases: Array<[Record<string, unknown>, string]> = [
    [{ hsCode: "" }, "0044"],
    [{ hsCode: "11010010" }, "0052"],
    [{ uoM: "Box" }, "0099"],
    [{ saleType: "" }, "0013"],
    [{ salesTaxApplicable: 100 }, "0104"],
    [{ quantity: "2" }, "0021"],
    [{ totalValues: null }, "0300"],
  ];
  for (const [overrides, code] of itemCases) {
    const body = invoice();
    Object.assign((body.items as any[])[0], overrides);
    const { json } = await post(PATHS.sandboxSubmit, body);
    assert.equal(json.validationResponse.invoiceStatuses[0].errorCode, code, JSON.stringify(overrides));
  }
});

test("sandbox requires a scenario; production does not", async () => {
  const sandbox = await post(PATHS.sandboxSubmit, invoice({ scenarioId: undefined }));
  assert.equal(sandbox.json.validationResponse.statusCode, "01");
  const production = await post(PATHS.productionSubmit, invoice({ scenarioId: undefined }));
  assert.equal(production.json.validationResponse.status, "Valid");
});

test("missing bearer token is HTTP 401 (§4.1.6)", async () => {
  const reply = await fetch(`${base}${PATHS.sandboxSubmit}`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(invoice()),
  });
  assert.equal(reply.status, 401);
});

test("tokens bound to sellers: unknown token 401, other seller 0401", async () => {
  const bound = createApp({ log: () => {}, tokens: { "tok-a": "7000007" } }).listen(0, "127.0.0.1");
  await once(bound, "listening");
  const url = `http://127.0.0.1:${(bound.address() as AddressInfo).port}${PATHS.sandboxSubmit}`;
  const send = (token: string, seller: string) =>
    fetch(url, {
      method: "POST",
      headers: { "content-type": "application/json", authorization: `Bearer ${token}` },
      body: JSON.stringify(invoice({ sellerNTNCNIC: seller })),
    });
  try {
    assert.equal((await send("nope", "7000007")).status, 401);
    const mismatch = (await (await send("tok-a", "1234567")).json()) as any;
    assert.equal(mismatch.validationResponse.errorCode, "0401");
    const ok = (await (await send("tok-a", "7000007")).json()) as any;
    assert.equal(ok.validationResponse.status, "Valid");
  } finally {
    bound.closeAllConnections();
    bound.close();
  }
});

test("armed faults apply to the next N calls, then clear", async () => {
  const arm = await fetch(`${base}/__mock/fault`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ mode: "http500", times: 1 }),
  });
  assert.equal(arm.status, 200);
  assert.equal((await post(PATHS.sandboxSubmit, invoice())).status, 500);
  assert.equal((await post(PATHS.sandboxSubmit, invoice())).status, 200);
});

test("fault modes produce the documented failure shapes", async () => {
  const unauthorized = await post(PATHS.sandboxSubmit, invoice(), { "x-mock-fbr-fault": "unauthorized" });
  assert.equal(unauthorized.status, 401);

  const malformed = await post(PATHS.sandboxSubmit, invoice(), { "x-mock-fbr-fault": "malformed" });
  assert.equal(malformed.status, 200);
  assert.equal(malformed.json, null);

  const reject = await post(PATHS.sandboxSubmit, invoice(), { "x-mock-fbr-fault": "reject" });
  assert.equal(reject.json.invoiceNumber, undefined);
  assert.equal(reject.json.validationResponse.statusCode, "01");

  const mixed = await post(PATHS.sandboxSubmit, invoice(), { "x-mock-fbr-fault": "mixed" });
  assert.match(mixed.json.invoiceNumber, /DI/);
  const statuses = mixed.json.validationResponse.invoiceStatuses;
  assert.equal(statuses[0].statusCode, "00");
  assert.equal(statuses[1].statusCode, "01");

  await assert.rejects(post(PATHS.sandboxSubmit, invoice(), { "x-mock-fbr-fault": "drop" }));
});

test("timeout fault holds the connection until the client gives up", async () => {
  await assert.rejects(
    fetch(`${base}${PATHS.sandboxSubmit}`, {
      method: "POST",
      headers: { "content-type": "application/json", authorization: "Bearer t", "x-mock-fbr-fault": "timeout" },
      body: JSON.stringify(invoice()),
      signal: AbortSignal.timeout(200),
    }),
  );
});

test("calls are recorded for inspection", async () => {
  await fetch(`${base}/__mock/requests`, { method: "DELETE" });
  await post(PATHS.sandboxSubmit, invoice());
  const recorded = (await (await fetch(`${base}/__mock/requests`)).json()) as any[];
  assert.equal(recorded.length, 1);
  assert.equal(recorded[0].path, PATHS.sandboxSubmit);
  assert.equal(recorded[0].httpStatus, 200);
});
