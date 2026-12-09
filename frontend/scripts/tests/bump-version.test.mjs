import assert from "node:assert/strict";
import {
  mkdirSync,
  mkdtempSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";
import { bumpVersion, nextVersion } from "../bump-version.mjs";

test("nextVersion bumps each part and resets the lower ones", () => {
  assert.equal(nextVersion("1.2.3", "patch"), "1.2.4");
  assert.equal(nextVersion("1.2.3", "minor"), "1.3.0");
  assert.equal(nextVersion("1.2.3", "major"), "2.0.0");
  assert.equal(nextVersion("1.2.3", "4.0.0"), "4.0.0");
});

test("nextVersion rejects unknown bumps", () => {
  assert.throws(() => nextVersion("1.2.3", "huge"), /patch, minor, major/);
  assert.throws(() => nextVersion("1.2.3", undefined), /patch, minor, major/);
});

test("bumpVersion updates package.json, tauri.conf.json, Cargo.toml and Cargo.lock", (t) => {
  const root = mkdtempSync(join(tmpdir(), "sastapos-bump-"));
  t.after(() => rmSync(root, { recursive: true, force: true }));
  mkdirSync(join(root, "src-tauri"));
  writeFileSync(
    join(root, "package.json"),
    '{ "name": "x", "version": "0.1.0" }',
  );
  writeFileSync(
    join(root, "src-tauri/tauri.conf.json"),
    '{ "productName": "x", "version": "0.1.0" }',
  );
  writeFileSync(
    join(root, "src-tauri/Cargo.toml"),
    '[package]\nname = "app"\nversion = "0.1.0"\n\n[dependencies]\ntauri = { version = "2.11.3" }\n',
  );
  writeFileSync(
    join(root, "src-tauri/Cargo.lock"),
    '[[package]]\nname = "anyhow"\nversion = "1.0.0"\n\n[[package]]\nname = "app"\nversion = "0.1.0"\n',
  );

  assert.equal(bumpVersion(root, "minor"), "0.2.0");

  const read = (file) => readFileSync(join(root, file), "utf8");
  assert.equal(JSON.parse(read("package.json")).version, "0.2.0");
  assert.equal(JSON.parse(read("src-tauri/tauri.conf.json")).version, "0.2.0");
  assert.match(read("src-tauri/Cargo.toml"), /name = "app"\nversion = "0.2.0"/);
  assert.match(
    read("src-tauri/Cargo.toml"),
    /tauri = \{ version = "2.11.3" \}/,
  );
  assert.match(
    read("src-tauri/Cargo.lock"),
    /name = "anyhow"\nversion = "1.0.0"/,
  );
  assert.match(read("src-tauri/Cargo.lock"), /name = "app"\nversion = "0.2.0"/);
});
