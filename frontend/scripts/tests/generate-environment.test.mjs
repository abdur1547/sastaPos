import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import {
  copyFileSync,
  existsSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";

function generate(
  t,
  { dotenv, apiBaseUrl, powersyncEndpoint, onlinePollIntervalMs } = {},
) {
  const root = mkdtempSync(join(tmpdir(), "sastapos-env-"));
  t.after(() => rmSync(root, { recursive: true, force: true }));
  mkdirSync(join(root, "scripts"));
  mkdirSync(join(root, "src/environments"), { recursive: true });
  const script = join(root, "scripts/generate-environment.mjs");
  copyFileSync(new URL("../generate-environment.mjs", import.meta.url), script);
  if (dotenv !== undefined) {
    writeFileSync(join(root, ".env"), dotenv);
  }
  const env = { ...process.env };
  delete env.API_BASE_URL;
  delete env.POWERSYNC_ENDPOINT;
  delete env.ONLINE_POLL_INTERVAL_MS;
  delete env.ONLINE_POLL_INTERVAL;
  if (apiBaseUrl !== undefined) {
    env.API_BASE_URL = apiBaseUrl;
  }
  if (powersyncEndpoint !== undefined) {
    env.POWERSYNC_ENDPOINT = powersyncEndpoint;
  }
  if (onlinePollIntervalMs !== undefined) {
    env.ONLINE_POLL_INTERVAL_MS = onlinePollIntervalMs;
  }
  const result = spawnSync(process.execPath, [script], {
    env,
    encoding: "utf8",
    cwd: tmpdir(),
  });
  assert.ifError(result.error);
  const output = join(root, "src/environments/environment.generated.ts");
  return { ...result, output };
}

test("loads the frontend .env independent of the working directory and excludes other variables", (t) => {
  const result = generate(t, {
    dotenv:
      '# public configuration\nAPI_BASE_URL="https://api.example.com/"\nSERVER_SECRET=not-for-the-browser\n',
  });
  assert.equal(result.status, 0, result.stderr);
  assert.equal(
    readFileSync(result.output, "utf8"),
    'export const buildEnvironment = {\n  apiBaseUrl: "https://api.example.com",\n  powersyncEndpoint: "http://localhost:8081",\n  onlinePollIntervalMs: 300000,\n};\n',
  );
});

test("process environment overrides .env", (t) => {
  const result = generate(t, {
    dotenv: "API_BASE_URL=http://localhost:8090",
    apiBaseUrl: "https://production.example.com",
    powersyncEndpoint: "https://powersync.example.com",
    onlinePollIntervalMs: "60000",
  });
  assert.equal(result.status, 0, result.stderr);
  const content = readFileSync(result.output, "utf8");
  assert.match(content, /https:\/\/production\.example\.com/);
  assert.match(content, /https:\/\/powersync\.example\.com/);
  assert.match(content, /onlinePollIntervalMs: 60000/);
});

test("builds without .env when the process supplies the URL", (t) => {
  const result = generate(t, { apiBaseUrl: "http://localhost:8090" });
  assert.equal(result.status, 0, result.stderr);
  assert.match(readFileSync(result.output, "utf8"), /http:\/\/localhost:8090/);
});

for (const apiBaseUrl of [
  undefined,
  "",
  "not-a-url",
  "ftp://example.com",
  "https://user:password@example.com",
  "https://example.com?key=value",
  "https://example.com#fragment",
]) {
  test(`rejects missing or invalid API_BASE_URL: ${JSON.stringify(apiBaseUrl)}`, (t) => {
    const result = generate(t, { apiBaseUrl });
    assert.notEqual(result.status, 0);
    assert.match(result.stderr, /API_BASE_URL|Invalid URL/);
    assert.equal(existsSync(result.output), false);
  });
}

for (const powersyncEndpoint of [
  "not-a-url",
  "ftp://example.com",
  "https://user:password@example.com",
  "https://example.com?key=value",
  "https://example.com#fragment",
]) {
  test(`rejects invalid POWERSYNC_ENDPOINT: ${JSON.stringify(powersyncEndpoint)}`, (t) => {
    const result = generate(t, {
      apiBaseUrl: "http://localhost:8090",
      powersyncEndpoint,
    });
    assert.notEqual(result.status, 0);
    assert.match(result.stderr, /POWERSYNC_ENDPOINT|Invalid URL/);
    assert.equal(existsSync(result.output), false);
  });
}

for (const onlinePollIntervalMs of ["-1", "0", "abc"]) {
  test(`rejects invalid ONLINE_POLL_INTERVAL_MS: ${JSON.stringify(onlinePollIntervalMs)}`, (t) => {
    const result = generate(t, {
      apiBaseUrl: "http://localhost:8090",
      onlinePollIntervalMs,
    });
    assert.notEqual(result.status, 0);
    assert.match(result.stderr, /ONLINE_POLL_INTERVAL_MS/);
    assert.equal(existsSync(result.output), false);
  });
}
