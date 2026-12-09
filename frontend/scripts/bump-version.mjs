// Bumps the app version in every file that carries it, so the installer,
// the updater manifest and the About screen all agree.
//
//   node scripts/bump-version.mjs patch|minor|major|<x.y.z>
//
// Prints the new version on stdout.
import { readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const SEMVER = /^(\d+)\.(\d+)\.(\d+)$/;

export function nextVersion(current, bump) {
  const match = SEMVER.exec(current);
  if (!match) {
    throw new Error(`Current version "${current}" is not x.y.z.`);
  }
  const [major, minor, patch] = match.slice(1).map(Number);
  switch (bump) {
    case "major":
      return `${major + 1}.0.0`;
    case "minor":
      return `${major}.${minor + 1}.0`;
    case "patch":
      return `${major}.${minor}.${patch + 1}`;
    default:
      if (!SEMVER.test(bump ?? "")) {
        throw new Error(
          `Bump must be patch, minor, major or an x.y.z version, got "${bump}".`,
        );
      }
      return bump;
  }
}

function replaceOnce(text, pattern, replacement, file) {
  if (!pattern.test(text)) {
    throw new Error(`Could not find the app version in ${file}.`);
  }
  return text.replace(pattern, replacement);
}

export function bumpVersion(root, bump) {
  const pkgPath = join(root, "package.json");
  const pkg = JSON.parse(readFileSync(pkgPath, "utf8"));
  const version = nextVersion(pkg.version, bump);

  pkg.version = version;
  writeFileSync(pkgPath, `${JSON.stringify(pkg, null, 2)}\n`);

  const confPath = join(root, "src-tauri/tauri.conf.json");
  const conf = JSON.parse(readFileSync(confPath, "utf8"));
  conf.version = version;
  writeFileSync(confPath, `${JSON.stringify(conf, null, 2)}\n`);

  const cargoPath = join(root, "src-tauri/Cargo.toml");
  writeFileSync(
    cargoPath,
    replaceOnce(
      readFileSync(cargoPath, "utf8"),
      /(\[package\][^[]*?\nversion = ")[^"]+(")/,
      `$1${version}$2`,
      "Cargo.toml",
    ),
  );

  const lockPath = join(root, "src-tauri/Cargo.lock");
  writeFileSync(
    lockPath,
    replaceOnce(
      readFileSync(lockPath, "utf8"),
      /(\nname = "app"\nversion = ")[^"]+(")/,
      `$1${version}$2`,
      "Cargo.lock",
    ),
  );

  return version;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const root = fileURLToPath(new URL("../", import.meta.url));
  console.log(bumpVersion(root, process.argv[2]));
}
