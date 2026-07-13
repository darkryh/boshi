#!/usr/bin/env bash
# Install one immutable Boshi release, gate it, and automatically restore the previous release.
set -Eeuo pipefail

SERVICE_NAME="${SERVICE_NAME:-boshi.service}"
APP_ROOT="${APP_ROOT:-/opt/boshi}"
RELEASES_DIR="${RELEASES_DIR:-${APP_ROOT}/releases}"
CURRENT_LINK="${CURRENT_LINK:-${APP_ROOT}/current}"
LOCK_DIR="${LOCK_DIR:-${APP_ROOT}/deploy.lock}"
JAR_NAME="${JAR_NAME:-boshi-server.jar}"
HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:8090/ready/production}"
SMTP_HOST="${SMTP_HOST:-127.0.0.1}"
SMTP_PORT="${SMTP_PORT:-25}"
HEALTH_RETRIES="${HEALTH_RETRIES:-60}"
HEALTH_DELAY="${HEALTH_DELAY:-2}"
KEEP_RELEASES="${KEEP_RELEASES:-7}"
BACKUP_BEFORE_DEPLOY="${BACKUP_BEFORE_DEPLOY:-true}"
SUDO_BIN="${SUDO_BIN:-sudo}"
SYSTEMCTL_BIN="${SYSTEMCTL_BIN:-/usr/bin/systemctl}"
BACKUP_BIN="${BACKUP_BIN:-/usr/local/sbin/boshi-db-backup}"

NEW_JAR=""
EXPECTED_SHA256=""
REVISION=""
REQUIRE_SMTP=false
DEPLOY_OK=false
SWITCHED=false
PREVIOUS_RELEASE=""
NEW_RELEASE=""

usage() {
  echo "Usage: $0 --jar PATH --sha256 HEX --revision GIT_SHA [--require-smtp]" >&2
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --jar) NEW_JAR="${2:-}"; shift 2 ;;
    --sha256) EXPECTED_SHA256="${2:-}"; shift 2 ;;
    --revision) REVISION="${2:-}"; shift 2 ;;
    --require-smtp) REQUIRE_SMTP=true; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown argument: $1" >&2; usage; exit 2 ;;
  esac
done

[[ -f "$NEW_JAR" ]] || { echo "JAR not found: $NEW_JAR" >&2; exit 2; }
[[ "$EXPECTED_SHA256" =~ ^[0-9a-f]{64}$ ]] || { echo "Invalid SHA-256" >&2; exit 2; }
[[ "$REVISION" =~ ^[0-9a-f]{7,64}$ ]] || { echo "Invalid revision" >&2; exit 2; }
command -v curl >/dev/null || { echo "curl is required" >&2; exit 2; }
command -v python3 >/dev/null || { echo "python3 is required for atomic release switching" >&2; exit 2; }

actual_sha256="$(sha256sum "$NEW_JAR" | awk '{print $1}')"
[[ "$actual_sha256" == "$EXPECTED_SHA256" ]] || {
  echo "Artifact checksum mismatch: expected $EXPECTED_SHA256, got $actual_sha256" >&2
  exit 1
}

acquire_lock() {
  if mkdir "$LOCK_DIR" 2>/dev/null; then
    printf '%s\n' "$$" >"$LOCK_DIR/pid"
    return 0
  fi
  local owner=""
  [[ -r "$LOCK_DIR/pid" ]] && owner="$(cat "$LOCK_DIR/pid")"
  if [[ "$owner" =~ ^[0-9]+$ ]] && ! kill -0 "$owner" 2>/dev/null; then
    rm -f "$LOCK_DIR/pid"
    rmdir "$LOCK_DIR" 2>/dev/null || true
    mkdir "$LOCK_DIR"
    printf '%s\n' "$$" >"$LOCK_DIR/pid"
    return 0
  fi
  echo "Another Boshi deployment is already running${owner:+ (pid $owner)}" >&2
  return 75
}

release_lock() {
  rm -f "$LOCK_DIR/pid"
  rmdir "$LOCK_DIR" 2>/dev/null || true
}

acquire_lock || exit $?

restart_service() { "$SUDO_BIN" -n "$SYSTEMCTL_BIN" restart "$SERVICE_NAME"; }
service_active() { "$SYSTEMCTL_BIN" is-active --quiet "$SERVICE_NAME"; }
atomic_link() {
  local target="$1"
  local temporary="${CURRENT_LINK}.next.$$"
  ln -s "$target" "$temporary"
  python3 -c 'import os, sys; os.replace(sys.argv[1], sys.argv[2])' "$temporary" "$CURRENT_LINK"
}

wait_for_readiness() {
  local expected_revision="${1:-}"
  local body="${APP_ROOT}/.readiness.$$.json"
  local ready=false
  for _ in $(seq 1 "$HEALTH_RETRIES"); do
    if curl --fail --silent --show-error --max-time 5 "$HEALTH_URL" >"$body" 2>/dev/null; then
      if [[ -z "$expected_revision" ]] || grep -Fq "\"revision\":\"${expected_revision}\"" "$body"; then
        ready=true
        break
      fi
    fi
    sleep "$HEALTH_DELAY"
  done
  if [[ "$ready" != true ]]; then
    echo "Readiness gate failed: $HEALTH_URL" >&2
    [[ -s "$body" ]] && head -c 2000 "$body" >&2
    rm -f "$body"
    return 1
  fi
  rm -f "$body"
}

smtp_gate() {
  # Expansion is intentionally deferred to the child Bash receiving host/port as positional args.
  # shellcheck disable=SC2016
  timeout 8 bash -c '
    exec 3<>"/dev/tcp/$1/$2"
    IFS= read -r banner <&3
    [[ "$banner" == 220* ]]
    printf "EHLO deploy.boshi.local\r\n" >&3
    IFS= read -r response <&3
    [[ "$response" == 250* ]]
    printf "QUIT\r\n" >&3
  ' -- "$SMTP_HOST" "$SMTP_PORT"
}

rollback_after_failure() {
  local rc=$?
  trap - EXIT
  if [[ "$DEPLOY_OK" == true ]]; then
    release_lock
    exit 0
  fi
  echo "Deployment failed (rc=$rc)." >&2
  if [[ "$SWITCHED" == true && -n "$PREVIOUS_RELEASE" && -d "$PREVIOUS_RELEASE" ]]; then
    echo "Restoring previous release: $PREVIOUS_RELEASE" >&2
    atomic_link "$PREVIOUS_RELEASE"
    restart_service || true
    if wait_for_readiness ""; then
      echo "Rollback health verification passed." >&2
    else
      echo "CRITICAL: rollback release did not become ready." >&2
    fi
  fi
  [[ -n "$NEW_RELEASE" && -d "$NEW_RELEASE" ]] && rm -rf "$NEW_RELEASE"
  release_lock
  exit "$((rc == 0 ? 1 : rc))"
}
trap rollback_after_failure EXIT

if [[ -L "$CURRENT_LINK" ]]; then
  PREVIOUS_RELEASE="$(readlink -f "$CURRENT_LINK")"
fi

release_id="$(date -u +%Y%m%dT%H%M%SZ)_${REVISION:0:12}"
NEW_RELEASE="${RELEASES_DIR}/${release_id}"
[[ ! -e "$NEW_RELEASE" ]] || { echo "Release already exists: $NEW_RELEASE" >&2; exit 1; }

if [[ "$BACKUP_BEFORE_DEPLOY" == true ]]; then
  echo "==> Creating verified PostgreSQL backup"
  "$SUDO_BIN" -n "$BACKUP_BIN" "$release_id"
fi

echo "==> Installing release $release_id"
mkdir -m 0750 "$NEW_RELEASE"
install -m 0640 "$NEW_JAR" "$NEW_RELEASE/$JAR_NAME"
cat >"$NEW_RELEASE/release.env" <<RELEASE
BOSHI_RELEASE_SHA=$REVISION
BOSHI_ARTIFACT_SHA256=$EXPECTED_SHA256
RELEASE
chmod 0640 "$NEW_RELEASE/release.env"

echo "==> Atomically switching current release"
atomic_link "$NEW_RELEASE"
SWITCHED=true

echo "==> Restarting $SERVICE_NAME"
restart_service
for _ in $(seq 1 30); do service_active && break; sleep 1; done
service_active

echo "==> Checking dependency-aware readiness"
wait_for_readiness "$REVISION"

if [[ "$REQUIRE_SMTP" == true ]]; then
  echo "==> Checking SMTP banner and EHLO"
  smtp_gate
fi

DEPLOY_OK=true
trap - EXIT
trap release_lock EXIT

echo "==> Pruning old releases (keep $KEEP_RELEASES)"
current_target="$(readlink -f "$CURRENT_LINK")"
releases=()
while IFS= read -r release; do
  [[ -n "$release" ]] && releases+=("$release")
done < <(ls -1dt "$RELEASES_DIR"/*/ 2>/dev/null || true)
for ((index=KEEP_RELEASES; index<${#releases[@]}; index++)); do
  candidate="${releases[$index]%/}"
  [[ "$(readlink -f "$candidate")" == "$current_target" ]] && continue
  rm -rf "$candidate"
done

echo "DEPLOYMENT_OK release=$release_id revision=$REVISION sha256=$EXPECTED_SHA256"
