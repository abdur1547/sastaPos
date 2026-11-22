# Tauri Auto-Updater Setup & Release Guide

This document outlines how the auto-updater works in **Counter POS (SadaPOS)**, how to generate cryptographic signing keys, how to configure releases, and how to publish updates so desktop users receive them automatically.

---

## 1. Overview of Architecture

The auto-update system is built on **Tauri v2** and comprises:
- **Rust Backend (`frontend/src-tauri`)**:
  - `tauri-plugin-updater`: Verifies cryptographic signatures, downloads release binaries, and installs updates.
  - `tauri-plugin-process`: Restarts the application into the updated version after installation.
  - Enabled `"createUpdaterArtifacts": true` in `tauri.conf.json` so build steps generate `.sig` files and `latest.json`.
- **Angular Frontend (`frontend/src/app/core/updater`)**:
  - `UpdaterService`: Safe desktop-aware service (`isTauri()`) checking endpoints and managing reactive state signals (`status`, `downloadProgress`, `availableUpdate`).
  - `UpdateDialogComponent`: Modal UI displaying version comparisons, release notes, live download progress (MB & %), and one-click restart.
  - Integrated in Topbar (`app.component.html`) for silent startup checks and badge notifications, plus manual checking under **Store Settings -> App updates**.

---

## 2. Generating Signing Keys (One-Time Setup)

Tauri requires update packages to be cryptographically signed with an **Ed25519** keypair.

### Step 1: Generate the Keypair
Run the Tauri CLI signer tool:
```bash
cd frontend
npx @tauri-apps/cli signer generate -w ~/.tauri/sastapos.key
```

When prompted:
1. Provide a strong password (or press Enter if using a passwordless private key).
2. The command will output:
   - **Private key location**: saved to `~/.tauri/sastapos.key` (or your chosen path).
   - **Public key string**: printed in the terminal (starts with something like `dW50cnVzdGVkIGNvbW1lbnQ...`).

> [!CAUTION]
> **Keep your private key secure!** Never commit the `.key` file or private key password to version control. If lost, existing clients will not trust updates signed with a new key without reinstalling.

---

## 3. Configuring `tauri.conf.json`

Open `frontend/src-tauri/tauri.conf.json` and insert your generated **public key**:

```json
{
  "bundle": {
    "active": true,
    "targets": "all",
    "createUpdaterArtifacts": true
  },
  "plugins": {
    "updater": {
      "endpoints": [
        "https://github.com/abdur1547/sastaPos/releases/latest/download/latest.json"
      ],
      "pubkey": "YOUR_GENERATED_PUBLIC_KEY_STRING_HERE"
    }
  }
}
```

*Note: You can specify multiple endpoints if you host failover mirrors.*

---

## 4. Building Releases with Updater Artifacts

When building release bundles with `"createUpdaterArtifacts": true`, Tauri must have access to the private key to sign the output.

### Local Build:
```bash
# Set private key (either file path or raw string)
export TAURI_SIGNING_PRIVATE_KEY="/home/user/.tauri/sastapos.key"
# If you set a password when generating the key:
export TAURI_SIGNING_PRIVATE_KEY_PASSWORD="your-key-password"

cd frontend
yarn build:prod
npx @tauri-apps/cli build
```

The output in `frontend/src-tauri/target/release/bundle/` will include:
1. Standard installer binaries (e.g. `.deb`, `.AppImage`, `.msi`, `.exe`, `.dmg`).
2. Signature files (e.g. `*.tar.gz.sig`, `*.AppImage.sig`, `*.msi.zip.sig`).
3. A `latest.json` file summarizing release versions, release notes, platforms, download links, and signature hashes.

---

## 5. Publishing to GitHub Releases

When publishing a new version (e.g. tag `v0.2.0`):

1. **Bump versions**:
   - `frontend/package.json`: `"version": "0.2.0"`
   - `frontend/src-tauri/Cargo.toml`: `version = "0.2.0"`
   - `frontend/src-tauri/tauri.conf.json`: `"version": "0.2.0"`
2. **Upload assets to GitHub Release**:
   - Release binaries (e.g., `sastapos_0.2.0_amd64.AppImage`, `.deb`, `.exe`, `.dmg`)
   - All corresponding `.sig` files
   - The generated `latest.json` manifest

Because `tauri.conf.json` is configured with:
```
https://github.com/abdur1547/sastaPos/releases/latest/download/latest.json
```
Tauri clients will automatically fetch `latest.json` from the latest release, verify the version number against their current build, and prompt users when a higher version is available.

---

## 6. GitHub Actions CI/CD Workflow (Recommended)

To automate signing and releasing, configure GitHub Secrets in your repository:
- `TAURI_SIGNING_PRIVATE_KEY`: Content of `~/.tauri/sastapos.key`
- `TAURI_SIGNING_PRIVATE_KEY_PASSWORD`: Key password (if set)
- `GITHUB_TOKEN`: Provided automatically by GitHub Actions

Example release workflow (`.github/workflows/release.yml`):

```yaml
name: Release App

on:
  push:
    tags:
      - 'v*'

jobs:
  release:
    permissions:
      contents: write
    strategy:
      fail-fast: false
      matrix:
        include:
          - platform: 'ubuntu-22.04'
            args: '--bundles deb,appimage'
          - platform: 'windows-latest'
            args: '--bundles nsis'
          - platform: 'macos-latest'
            args: '--bundles dmg'

    runs-on: ${{ matrix.platform }}
    steps:
      - uses: actions/checkout@v4

      - name: Setup Node.js
        uses: actions/setup-node@v4
        with:
          node-version: 22
          cache: 'yarn'
          cache-dependency-path: frontend/yarn.lock

      - name: Install Rust
        uses: dtolnay/rust-toolchain@stable

      - name: Install Linux Dependencies (Ubuntu only)
        if: matrix.platform == 'ubuntu-22.04'
        run: |
          sudo apt-get update
          sudo apt-get install -y libwebkit2gtk-4.1-dev build-essential curl wget file libssl-dev libayatana-appindicator3-dev librsvg2-dev

      - name: Install Frontend Dependencies
        run: |
          cd frontend
          yarn install --frozen-lockfile

      - name: Build Application & Sign
        uses: tauri-apps/tauri-action@v0
        env:
          GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}
          TAURI_SIGNING_PRIVATE_KEY: ${{ secrets.TAURI_SIGNING_PRIVATE_KEY }}
          TAURI_SIGNING_PRIVATE_KEY_PASSWORD: ${{ secrets.TAURI_SIGNING_PRIVATE_KEY_PASSWORD }}
        with:
          projectPath: './frontend'
          tagName: ${{ github.ref_name }}
          releaseName: 'Counter POS ${{ github.ref_name }}'
          releaseBody: 'See changelog for release details.'
          releaseDraft: false
          prerelease: false
          args: ${{ matrix.args }}
```

---

## 7. How the Client Experience Works

1. **Automatic Startup Check**:
   - `AppComponent` triggers `updater.checkForUpdates({ silent: true })` 3.5 seconds after launch.
   - If a new version exists, an **Update vX.Y.Z** badge appears in the topbar and the update modal is presented.
2. **Manual Check**:
   - Users can navigate to **Store Settings -> App updates** at any time and click **Check for updates**.
3. **Download & Verification**:
   - The user clicks **Download & Install**.
   - Download progress is shown in real time (bytes and percentage).
   - Tauri checks the signature against `pubkey`. If the signature doesn't match or the file was tampered with, installation is aborted for safety.
4. **Restart**:
   - When finished, the user is offered **Restart Now**.
   - macOS / Linux calls `relaunchApp()`; Windows executes the installer and restarts automatically.
