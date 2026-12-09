#!/usr/bin/env bash
# Deploys (or rolls back) the backend to an image built by the
# "Release backend image" workflow.
#
#   scripts/deploy-backend.sh sha-abc1234     deploy that build
#   scripts/deploy-backend.sh latest          deploy the newest build
#   scripts/deploy-backend.sh --current       show which image is running
#
# What it does:
#   1. pulls ghcr.io/<owner>/sastapos-backend:<tag>
#   2. writes BACKEND_IMAGE=<image> into the root .env, so later
#      `docker compose up` runs (or a reboot) keep this version
#   3. replaces only the backend container (postgres and PowerSync keep running)
#   4. waits for the health check; if it fails, puts the previous image back
#
# Options:
#   --env-file <path>       default: .env next to the compose file
#   --compose-file <path>   default: docker-compose.prod.yml in the repo root
#   --timeout <seconds>     how long to wait for healthy, default 300
#
# A private image needs a one-time `docker login ghcr.io` on the server
# (personal access token with read:packages).
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REGISTRY_IMAGE="${REGISTRY_IMAGE:-ghcr.io/abdur1547/sastapos-backend}"
COMPOSE_FILE="$REPO_ROOT/docker-compose.prod.yml"
ENV_FILE=""
TIMEOUT=300
TAG=""
SHOW_CURRENT=false

usage() {
  sed -n '2,23p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

log() { printf '\033[1;34m==>\033[0m %s\n' "$*"; }
fail() { printf '\033[1;31mError:\033[0m %s\n' "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --env-file) ENV_FILE="${2:?--env-file needs a path}"; shift 2 ;;
    --compose-file) COMPOSE_FILE="${2:?--compose-file needs a path}"; shift 2 ;;
    --timeout) TIMEOUT="${2:?--timeout needs seconds}"; shift 2 ;;
    --current) SHOW_CURRENT=true; shift ;;
    -h|--help) usage 0 ;;
    -*) fail "unknown option $1 (see --help)" ;;
    *) [[ -z "$TAG" ]] || fail "only one image tag can be given"; TAG="$1"; shift ;;
  esac
done

[[ -f "$COMPOSE_FILE" ]] || fail "compose file not found: $COMPOSE_FILE"
ENV_FILE="${ENV_FILE:-$(dirname "$COMPOSE_FILE")/.env}"
[[ -f "$ENV_FILE" ]] || fail "env file not found: $ENV_FILE"
[[ "$TIMEOUT" =~ ^[0-9]+$ ]] || fail "--timeout must be a number of seconds"

compose() { docker compose -f "$COMPOSE_FILE" --env-file "$ENV_FILE" "$@"; }

backend_container() { compose ps -q backend 2>/dev/null || true; }

running_image() {
  local id
  id="$(backend_container)"
  [[ -n "$id" ]] && docker inspect -f '{{.Config.Image}}' "$id" 2>/dev/null || true
}

# Sets BACKEND_IMAGE in the env file, replacing an existing (uncommented) line.
set_env_image() {
  local image="$1" tmp
  tmp="$(mktemp "$ENV_FILE.XXXXXX")"
  if grep -q '^BACKEND_IMAGE=' "$ENV_FILE"; then
    sed "s|^BACKEND_IMAGE=.*|BACKEND_IMAGE=$image|" "$ENV_FILE" > "$tmp"
  else
    cat "$ENV_FILE" > "$tmp"
    [[ -z "$(tail -c1 "$ENV_FILE")" ]] || echo >> "$tmp"
    echo "BACKEND_IMAGE=$image" >> "$tmp"
  fi
  chmod --reference="$ENV_FILE" "$tmp" 2>/dev/null || true
  mv "$tmp" "$ENV_FILE"
}

# Replaces the backend container and waits until Docker reports it healthy.
start_and_wait() {
  compose up -d --no-build --no-deps backend

  local id status deadline=$((SECONDS + TIMEOUT))
  while (( SECONDS < deadline )); do
    id="$(backend_container)"
    status="$( [[ -n "$id" ]] && docker inspect -f '{{.State.Health.Status}}' "$id" 2>/dev/null || echo starting)"
    case "$status" in
      healthy) return 0 ;;
      unhealthy) return 1 ;;
    esac
    printf '.'
    sleep 5
  done
  echo
  return 1
}

if $SHOW_CURRENT; then
  current="$(running_image)"
  echo "Running:  ${current:-<backend is not running>}"
  echo "In .env:  $(grep '^BACKEND_IMAGE=' "$ENV_FILE" | cut -d= -f2- || echo '<not set>')"
  exit 0
fi

[[ -n "$TAG" ]] || usage 1
[[ "$TAG" =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$ ]] || fail "'$TAG' is not a valid image tag"

NEW_IMAGE="$REGISTRY_IMAGE:$TAG"
PREVIOUS_IMAGE="$(running_image)"

log "Pulling $NEW_IMAGE"
docker pull "$NEW_IMAGE"

if [[ "$TAG" == "latest" ]]; then
  # Pin the exact build in .env so a later restart can't silently move to a newer `latest`.
  digest="$(docker image inspect -f '{{index .RepoDigests 0}}' "$NEW_IMAGE" 2>/dev/null || true)"
  [[ -n "$digest" ]] && NEW_IMAGE="$digest"
fi

log "Previous image: ${PREVIOUS_IMAGE:-<none running>}"
log "Deploying:      $NEW_IMAGE"
set_env_image "$NEW_IMAGE"

if start_and_wait; then
  echo
  log "Backend is healthy on $NEW_IMAGE"
  docker image prune -f >/dev/null || true
  exit 0
fi

echo
printf '\033[1;31mNew backend did not become healthy.\033[0m Last log lines:\n' >&2
compose logs --tail 40 backend >&2 || true

if [[ -z "$PREVIOUS_IMAGE" ]]; then
  fail "no previous image to roll back to; BACKEND_IMAGE stays at $NEW_IMAGE"
fi

log "Rolling back to $PREVIOUS_IMAGE"
set_env_image "$PREVIOUS_IMAGE"
if start_and_wait; then
  echo
  fail "deploy failed; rolled back to $PREVIOUS_IMAGE, which is healthy"
fi
fail "deploy failed and the rollback to $PREVIOUS_IMAGE is not healthy either; check 'docker compose logs backend'"
