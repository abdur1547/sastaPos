import { createApp, parseTokens } from "./app.js";
import { ALL_PATHS } from "./contract.js";

const port = Number(process.env.PORT ?? 8244);
const host = process.env.HOST ?? "127.0.0.1";
const tokens = parseTokens(process.env.MOCK_FBR_TOKENS);

createApp({
  fault: process.env.MOCK_FBR_FAULT || undefined,
  latencyMs: Number(process.env.MOCK_FBR_LATENCY_MS ?? 0) || 0,
  tokens,
}).listen(port, host, () => {
  console.log(`[mock-fbr] FBR DI v1.12 mock on http://${host}:${port} (dev only, never production)`);
  for (const path of ALL_PATHS) console.log(`[mock-fbr]   POST ${path}`);
  console.log(`[mock-fbr]   control: GET /__mock/state, POST|DELETE /__mock/fault, GET|DELETE /__mock/requests`);
  console.log(
    Object.keys(tokens).length
      ? `[mock-fbr] tokens bound to sellers: ${Object.values(tokens).join(", ")}`
      : "[mock-fbr] any bearer token accepted (set MOCK_FBR_TOKENS to bind tokens to sellers)",
  );
});
