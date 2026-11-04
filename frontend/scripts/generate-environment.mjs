import { existsSync, writeFileSync } from "node:fs";
import { loadEnvFile } from "node:process";
import { fileURLToPath } from "node:url";

const root = new URL("../", import.meta.url);
const envFile = new URL(".env", root);

if (existsSync(envFile)) {
  loadEnvFile(fileURLToPath(envFile));
}

const apiBaseUrl = process.env.API_BASE_URL;

if (!apiBaseUrl) {
  throw new Error(
    "API_BASE_URL is required. Set it in frontend/.env or the build environment.",
  );
}

const url = new URL(apiBaseUrl);
if (
  !["http:", "https:"].includes(url.protocol) ||
  url.username ||
  url.password ||
  url.search ||
  url.hash
) {
  throw new Error(
    "API_BASE_URL must be an HTTP(S) URL without credentials, a query, or a fragment.",
  );
}

const rawPowersync = process.env.POWERSYNC_ENDPOINT || "http://localhost:8081";
const powersyncUrl = new URL(rawPowersync);
if (
  !["http:", "https:"].includes(powersyncUrl.protocol) ||
  powersyncUrl.username ||
  powersyncUrl.password ||
  powersyncUrl.search ||
  powersyncUrl.hash
) {
  throw new Error(
    "POWERSYNC_ENDPOINT must be an HTTP(S) URL without credentials, a query, or a fragment.",
  );
}

const DEFAULT_POLL_INTERVAL_MS = 5 * 60 * 1000;
let onlinePollIntervalMs = DEFAULT_POLL_INTERVAL_MS;
const rawPollInterval =
  process.env.ONLINE_POLL_INTERVAL_MS || process.env.ONLINE_POLL_INTERVAL;
if (rawPollInterval !== undefined && rawPollInterval !== "") {
  const parsed = Number(rawPollInterval);
  if (!Number.isFinite(parsed) || parsed <= 0) {
    throw new Error(
      "ONLINE_POLL_INTERVAL_MS must be a positive number of milliseconds.",
    );
  }
  onlinePollIntervalMs = Math.round(parsed);
}

writeFileSync(
  new URL("src/environments/environment.generated.ts", root),
  `export const buildEnvironment = {\n  apiBaseUrl: ${JSON.stringify(apiBaseUrl.replace(/\/+$/, ""))},\n  powersyncEndpoint: ${JSON.stringify(rawPowersync.replace(/\/+$/, ""))},\n  onlinePollIntervalMs: ${onlinePollIntervalMs},\n};\n`,
);
console.log("Generated Angular build environment.");
