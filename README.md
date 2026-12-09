# Sasta POS

An offline-first desktop point-of-sale system for shops in Pakistan. Sales and
stock keep working without internet and sync to the central backend when the
connection returns.

## Architecture

```text
Tauri desktop app (Angular UI + Rust + local SQLite via PowerSync)
        │  sync (:8081)                      │  REST + login (:8090)
        ▼                                    ▼
PowerSync service (Docker)                Spring Boot backend
        │  logical replication               │  JPA + Flyway
        └──────────────► PostgreSQL (source of truth) ◄──┘
```

- **Backend** issues HS256 JWTs at login (`aud=powersync`, `role`, `store_id`).
- **PowerSync** validates the same JWT and syncs only the user's store rows
  (`powersync/sync-config.yaml`).
- **Desktop app** keeps a local SQLite replica. Local writes are uploaded in
  batches to `POST /api/sync/upload`; failed batches stay queued and retry.

```text
.
├── docker-compose.yml       Dev Postgres + PowerSync
├── docker-compose.prod.yml  Prod backend + Postgres + PowerSync
├── .env.example             Prod settings
├── powersync/               PowerSync config and DB init script
├── backend/                 Spring Boot API
├── frontend/                Angular app + Tauri project (src-tauri/)
└── docs/                    Guides (auto-updater, FBR)
```

## Development setup

**Prerequisites:** Docker Compose v2.20+, Java 25, Node.js + Yarn 1.22,
Rust 1.77.2+ and the [Tauri system dependencies](https://v2.tauri.app/start/prerequisites/).

**One-time config:**

```bash
cp frontend/.env.example frontend/.env
cp frontend/src-tauri/.env.example frontend/src-tauri/.env
```

Dev infrastructure needs no other `.env` files: credentials are hardcoded for
local use only (database `sastaPos`, user `postgres`/`postgres`, ports `5432`
and `8081`). Don't override `JWT_SECRET` in dev unless you also change `PS_JWK_K`
in `docker-compose.yml`.

**Run (3 terminals):**

```bash
# 1. Postgres + PowerSync
docker compose up -d

# 2. Backend → http://localhost:8090 (Swagger: /swagger-ui/index.html)
cd backend && SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run

# 3. Desktop app
cd frontend && yarn install && yarn tauri dev
```

Flyway creates the schema when the backend starts. To wipe dev data:
`docker compose down -v && docker compose up -d`.

**First use:** sign up, create a store, then **log in again** — `store_id` is
only added to the JWT at login, and sync needs it.

### Useful dev tasks

- **Reset the local DB** (it's only a replica; close the app first):
  `cd frontend && yarn clean:db` (or `yarn tauri:dev:clean` to reset and start).
  Un-uploaded local writes are lost; login tokens stay in the OS keyring.
- **Seed test data:** in `yarn tauri dev` devtools console, run
  `await seedLocalDb()` / `await clearLocalSeed()`. Not available in production builds.
- **Add a synced table:** add a `SELECT` to `powersync/sync-config.yaml`, restart
  PowerSync (`docker compose restart powersync`), then add the table to
  `frontend/src/app/core/powersync/app-schema.ts`.
- **Local DB location** (`powersync.db`, shared by dev and packaged builds):
  Linux `~/.local/share/com.sastapos/`, macOS `~/Library/Application Support/com.sastapos/`,
  Windows `%APPDATA%\com.sastapos\`.

### Environment files

| File | Used by |
| --- | --- |
| [.env.example](.env.example) | Production Compose |
| [backend/.env.example](backend/.env.example) | Standalone backend (export it; Spring doesn't auto-load `.env`) |
| [frontend/.env.example](frontend/.env.example) | Angular build-time config (`API_BASE_URL` is baked into the bundle) |
| [frontend/src-tauri/.env.example](frontend/src-tauri/.env.example) | Rust side (`API_BASE_URL`, `POWERSYNC_ENDPOINT`); not bundled into packaged apps |

Each template marks values as **REQUIRED** or **NOT REQUIRED**. Leave optional
values unset rather than blank.

## Production setup

### 1. Server (backend + Postgres + PowerSync)

Needs only Docker Compose v2.20+ and OpenSSL on the host. Run from the repo root:

```bash
cp .env.example .env && chmod 600 .env
```

Edit `.env` and fill the four secrets, each with its own `openssl rand -hex 32`:
`POSTGRES_PASSWORD`, `JWT_SECRET`, `POWERSYNC_DB_PASSWORD`, `PS_API_TOKEN`.
`CORS_ALLOWED_ORIGINS` is prefilled with the Tauri origins
(`tauri://localhost` on Linux/macOS, `http(s)://tauri.localhost` on Windows);
keep the ones your clients use. Everything else can stay commented out.

```bash
# Start (also used to apply updates or .env changes)
docker compose -f docker-compose.prod.yml --env-file .env up -d --build --wait

# Check
curl --fail http://127.0.0.1:8090/
curl --fail http://127.0.0.1:8081/probes/liveness
docker compose -f docker-compose.prod.yml --env-file .env logs --tail=100

# Stop (keeps data — never add -v unless you want to delete the database)
docker compose -f docker-compose.prod.yml --env-file .env down
```

Things to know:

- Services bind to `127.0.0.1` only. For clients on other machines, put a TLS
  reverse proxy in front of `:8090` and `:8081` (PowerSync needs streaming
  support) and use the resulting HTTPS URLs.
- `docker compose restart` does **not** reload `.env`; rerun the `up` command.
- Changing passwords in `.env` does not change existing DB roles, and changing
  `JWT_SECRET` logs everyone out.
- Back up the database volume before upgrades.

### 2. Desktop app

#### a. Updater signing key (one time)

Release builds create signed auto-update artifacts, so `yarn tauri build`
**fails without a private signing key**. Generate one:

```bash
cd frontend
yarn tauri signer generate -w ~/.tauri/sastapos.key
```

This saves the **private key** to `~/.tauri/sastapos.key` and prints the
**public key**. Paste the public key into `plugins.updater.pubkey` in
[frontend/src-tauri/tauri.conf.json](frontend/src-tauri/tauri.conf.json) and commit that.

> Never commit the private key or its password. Back them up somewhere safe: if
> the key is lost, installed apps will reject future updates and must be
> reinstalled manually.

#### b. Build

```bash
# Server URLs (use HTTPS URLs for remote servers, http://localhost:8090 for same machine)
# Set API_BASE_URL in frontend/.env — it is baked into the app at build time.

export TAURI_SIGNING_PRIVATE_KEY="$HOME/.tauri/sastapos.key"   # path or key contents
export TAURI_SIGNING_PRIVATE_KEY_PASSWORD="your-key-password"  # omit if none

cd frontend && yarn tauri build
```

Output is in `frontend/src-tauri/target/release/bundle/`: installers plus `.sig`
files and `latest.json` for the updater.

At runtime the Rust side reads `API_BASE_URL` and `POWERSYNC_ENDPOINT` from the
launcher environment (defaults: `http://localhost:8090` and `http://localhost:8081`).
Set them when the server is on another machine. Never ship server secrets to clients.

#### c. Release an update

Bump the version in `frontend/package.json`, `frontend/src-tauri/Cargo.toml` and
`tauri.conf.json`, then upload the installers, `.sig` files and `latest.json`
to a GitHub release. Installed apps pick it up automatically. Full details and a
CI workflow: [docs/auto-updater-guide.md](docs/auto-updater-guide.md).

## Troubleshooting

- **Login fails with HTTP 403 `Invalid CORS request`** — the app's origin is
  missing from `CORS_ALLOWED_ORIGINS`. Add it, rerun the `up` command, and retry
  (no app rebuild needed). Check with:

  ```bash
  curl -i -X OPTIONS http://localhost:8090/api/auth/login \
    -H 'Origin: tauri://localhost' -H 'Access-Control-Request-Method: POST'
  ```

- **Nothing syncs** — log in again after creating the store; check
  `docker compose logs powersync`. To test sync without the app:

  ```bash
  TOKEN=$(curl -s localhost:8090/api/auth/login -H 'Content-Type: application/json' \
    -d '{"email":"you@example.com","password":"..."}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["accessToken"])')
  curl -s -m 5 -X POST localhost:8081/sync/stream -H 'Content-Type: application/json' \
    -H "Authorization: Bearer $TOKEN" -d '{"buckets":[],"include_checksum":true,"raw_data":true,"client_id":"t"}'
  ```

- **Invoice numbers** use a local per-device counter; they are not yet
  coordinated across multiple devices selling offline at the same time.

## More docs

- [Frontend / desktop](frontend/README.md)
- [Backend](backend/README.md)
- [PowerSync](powersync/README.md)
- [Auto-updater](docs/auto-updater-guide.md)
