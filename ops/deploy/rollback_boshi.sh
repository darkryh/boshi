#!/usr/bin/env bash
# Atomically select an existing Boshi release and restore the original target if validation fails.
set -Eeuo pipefail

SERVICE_NAME="${SERVICE_NAME:-boshi.service}"
APP_ROOT="${APP_ROOT:-/opt/boshi}"
RELEASES_DIR="${RELEASES_DIR:-${APP_ROOT}/releases}"
CURRENT_LINK="${CURRENT_LINK:-${APP_ROOT}/current}"
LOCK_DIR="${LOCK_DIR:-${APP_ROOT}/deploy.lock}"
HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:8090/ready/production}"
HEALTH_RETRIES="${HEALTH_RETRIES:-60}"
HEALTH_DELAY="${HEALTH_DELAY:-2}"
SMTP_HOST="${SMTP_HOST:-127.0.0.1}"
SMTP_PORT="${SMTP_PORT:-25}"
REQUIRE_SMTP=false
RELEASE_ID=""
SUDO_BIN="${SUDO_BIN:-sudo}"
SYSTEMCTL_BIN="${SYSTEMCTL_BIN:-/usr/bin/systemctl}"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --release) RELEASE_ID="${2:-}"; shift 2 ;;
    --require-smtp) REQUIRE_SMTP=true; shift ;;
    *) echo "Usage: $0 --release RELEASE_DIRECTORY [--require-smtp]" >&2; exit 2 ;;
  esac
done

[[ "$RELEASE_ID" =~ ^[0-9]{8}T[0-9]{6}Z_[0-9a-f]{7,12}$|^[0-9]{8}_[0-9]{6}$ ]] || {
  echo "Invalid release identifier" >&2
  exit 2
}
target="$RELEASES_DIR/$RELEASE_ID"
[[ -f "$target/boshi-server.jar" ]] || { echo "Release not found: $target" >&2; exit 2; }

if ! mkdir "$LOCK_DIR" 2>/dev/null; then
  echo "Another Boshi deployment is already running" >&2
  exit 75
fi
printf '%s\n' "$$" >"$LOCK_DIR/pid"
release_lock() { rm -f "$LOCK_DIR/pid"; rmdir "$LOCK_DIR" 2>/dev/null || true; }
trap release_lock EXIT

original="$(readlink -f "$CURRENT_LINK")"
revision="$(sed -n 's/^BOSHI_RELEASE_SHA=//p' "$target/release.env" 2>/dev/null | head -1)"
# Pre-workflow releases do not expose a revision in their readiness payload.
[[ "$revision" == "legacy" ]] && revision=""

switch_to() {
  local release="$1"
  local temporary="${CURRENT_LINK}.next.$$"
  ln -s "$release" "$temporary"
  python3 -c 'import os, sys; os.replace(sys.argv[1], sys.argv[2])' "$temporary" "$CURRENT_LINK"
  "$SUDO_BIN" -n "$SYSTEMCTL_BIN" restart "$SERVICE_NAME"
}

wait_ready() {
  local expected="${1:-}"
  local body="${APP_ROOT}/.rollback-readiness.$$.json"
  for _ in $(seq 1 "$HEALTH_RETRIES"); do
    if curl --fail --silent --max-time 5 "$HEALTH_URL" >"$body" 2>/dev/null; then
      if [[ -z "$expected" ]] || grep -Fq "\"revision\":\"${expected}\"" "$body"; then
        rm -f "$body"
        return 0
      fi
    fi
    sleep "$HEALTH_DELAY"
  done
  rm -f "$body"
  return 1
}

echo "==> Switching to $target"
switch_to "$target"
if ! wait_ready "$revision"; then
  echo "Rollback target failed readiness; restoring $original" >&2
  switch_to "$original"
  wait_ready "" || echo "CRITICAL: original release did not recover" >&2
  exit 1
fi

if [[ "$REQUIRE_SMTP" == true ]]; then
  # Expansion is intentionally deferred to the child Bash receiving host/port as positional args.
  # shellcheck disable=SC2016
  timeout 8 bash -c '
    exec 3<>"/dev/tcp/$1/$2"
    IFS= read -r banner <&3
    [[ "$banner" == 220* ]]
    printf "EHLO rollback.boshi.local\r\n" >&3
    IFS= read -r response <&3
    [[ "$response" == 250* ]]
  ' -- "$SMTP_HOST" "$SMTP_PORT"
fi

echo "ROLLBACK_OK release=$RELEASE_ID revision=${revision:-legacy}"
