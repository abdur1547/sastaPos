# mock-fbr-api

Dev-only stand-in for **FBR Digital Invoicing API v1.12** (PRAL technical documentation, 24 July 2025). It lets the Spring backend's FBR engine run end to end without FBR credentials. Never point production at it, and never use real FBR tokens or customer data with it.

It follows the PDF's wire contract: same paths, bearer auth with HTTP 401, field validation with FBR's sales error codes, and responses in the shape of the samples in §4.1.3–4.1.5 and §4.2.3–4.2.4. It can also inject the failures the backend has to survive.

## Run

```shell
yarn install
yarn dev        # http://127.0.0.1:8244 (PORT and HOST override)
yarn test
```

Point the backend at it (dev profile):

```shell
FBR_API_BASE_URL=http://127.0.0.1:8244 bash ./mvnw spring-boot:run
```

Any `Authorization: Bearer <token>` works unless you bind tokens to sellers (see below), so the credential binding can hold a dummy token.

| Env var | Effect |
| --- | --- |
| `PORT` / `HOST` | Listen address (default `127.0.0.1:8244`) |
| `MOCK_FBR_LATENCY_MS` | Delay on every invoice call, e.g. `3000`, to watch the receipt's FBR wait |
| `MOCK_FBR_TOKENS` | `token=NTN,token2=NTN2`. Unknown tokens get 401, and a seller that doesn't own the token gets error `0401`, as on real FBR |
| `MOCK_FBR_FAULT` | Start with a fault armed until cleared (modes below) |

## Endpoints

| Operation | Sandbox | Production |
| --- | --- | --- |
| Submit | `POST /di_data/v1/di/postinvoicedata_sb` | `POST /di_data/v1/di/postinvoicedata` |
| Validate only | `POST /di_data/v1/di/validateinvoicedata_sb` | `POST /di_data/v1/di/validateinvoicedata` |

Accepted submit (§4.1.3). Note that `invoiceStatuses` sits **inside** `validationResponse`, and `itemSNo` is a string:

```json
{
  "invoiceNumber": "7000007DI1765010000000",
  "dated": "2026-12-06 13:00:00",
  "validationResponse": {
    "statusCode": "00",
    "status": "Valid",
    "error": "",
    "invoiceStatuses": [
      { "itemSNo": "1", "statusCode": "00", "status": "Valid",
        "invoiceNo": "7000007DI1765010000000-1", "errorCode": "", "error": "" }
    ]
  }
}
```

The invoice number is the seller NTN/CNIC, `DI`, then epoch milliseconds, the same shape as the PDF sample.

- **Header error** (§4.1.4): `statusCode "01"`, `invoiceStatuses: null`, no `invoiceNumber`.
- **Item error** (§4.1.5): top level `statusCode "00"` with `status "Invalid"`, the failing items carry `"01"` and an error code, and every `invoiceNo` is `null`. No `invoiceNumber`.
- **Validate only** (§4.2.3): the same checks, but no invoice numbers are issued.

### What is checked

Header: invoice type (`Sale Invoice`/`Debit Note`, 0003), `YYYY-MM-DD` date (0042/0113), seller NTN 7 or CNIC 13 digits (0108), seller name/province (0001/0073), buyer registration type (0012/0053), a Registered buyer's NTN/CNIC (0009/0002), self-invoicing (0058), buyer name/province (0010/0074), debit-note reference (0026), and a `scenarioId` from SN001 to SN028 on sandbox paths.

Items: HS code present and dotted (0044/0052), rate (0046), UoM from FBR's list (0099), sale type (0013), numeric amounts (0018/0021/0300), and for percentage rates `salesTaxApplicable ≈ valueSalesExcludingST × rate` within Rs 1 (0104).

Logged as warnings only, because real FBR behaviour is not yet confirmed: a sale type that doesn't match the sandbox scenario, the 3rd Schedule tax formula, and `scenarioId` sent to production. Both `Pieces` and the PDF's `Numbers, pieces, units` are accepted until the sandbox confirms which spelling FBR wants.

## Failure injection

The backend can't add headers to its FBR calls, so you arm a fault through the control API and it applies to the next `times` invoice calls (or until cleared if you leave `times` out):

```shell
curl -X POST localhost:8244/__mock/fault -H 'content-type: application/json' -d '{"mode":"timeout","times":1}'
curl -X DELETE localhost:8244/__mock/fault        # back to normal
curl localhost:8244/__mock/state
curl localhost:8244/__mock/requests               # last 100 calls: request, response, warnings
```

With curl you can also send `X-Mock-FBR-Fault: <mode>` on a single call.

| Mode | What FBR appears to do | Backend should record |
| --- | --- | --- |
| `unauthorized` | HTTP 401 | Rejected, credential problem |
| `http500` | HTTP 500 | Outcome unknown |
| `reject` | 200, header Invalid (0001) | Rejected |
| `mixed` | 200, invoice number issued but item 2+ Invalid | Outcome unknown, no blind resend |
| `malformed` | 200 with an HTML page | Outcome unknown |
| `timeout` | Reads the request and never answers | Delivery unknown (read timeout) |
| `drop` | Reads the request and resets the connection | Delivery unknown (I/O error) |
| `slow` | Answers normally after `delayMs` (default 20000) | Accepted late, after the receipt's wait |

`mixed` has not been seen from FBR. It exists to show that the backend never treats a partial answer as a plain accept or reject.

## Not simulated

Reference APIs (§5), duplicate-invoice detection, token expiry, IP allowlisting, and FBR's real tax rules beyond the checks above. Passing this mock is not FBR certification; the open checks in the [integration plan](../docs/fbr-integration-plan.md) still need the real sandbox.
