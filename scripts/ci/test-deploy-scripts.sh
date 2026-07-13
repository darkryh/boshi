#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DEPLOY="$ROOT/ops/deploy/deploy_boshi.sh"
ROLLBACK="$ROOT/ops/deploy/rollback_boshi.sh"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

APP="$TMP/app"
BIN="$TMP/bin"
mkdir -p "$APP/releases/20260701T000000Z_1111111" "$BIN"
printf 'old artifact\n' >"$APP/releases/20260701T000000Z_1111111/boshi-server.jar"
cat >"$APP/releases/20260701T000000Z_1111111/release.env" <<'ENV'
BOSHI_RELEASE_SHA=1111111
BOSHI_ARTIFACT_SHA256=legacy
ENV
ln -s "$APP/releases/20260701T000000Z_1111111" "$APP/current"

cat >"$BIN/systemctl" <<'MOCK'
#!/usr/bin/env bash
case "$1" in
  restart) exit 0 ;;
  is-active) exit 0 ;;
  *) exit 0 ;;
esac
MOCK
cat >"$BIN/sudo" <<'MOCK'
#!/usr/bin/env bash
[[ "${1:-}" == "-n" ]] && shift
exec "$@"
MOCK
cat >"$BIN/curl" <<'MOCK'
#!/usr/bin/env bash
revision="$(sed -n 's/^BOSHI_RELEASE_SHA=//p' "$MOCK_APP_ROOT/current/release.env" | head -1)"
[[ -n "${MOCK_FAIL_REV:-}" && "$revision" == "$MOCK_FAIL_REV" ]] && exit 22
printf '{"status":"READY","revision":"%s"}\n' "$revision"
MOCK
chmod +x "$BIN/systemctl" "$BIN/sudo" "$BIN/curl"

common_env=(
  "PATH=$BIN:$PATH"
  "APP_ROOT=$APP"
  "RELEASES_DIR=$APP/releases"
  "CURRENT_LINK=$APP/current"
  "LOCK_DIR=$APP/deploy.lock"
  "BACKUP_BEFORE_DEPLOY=false"
  "HEALTH_RETRIES=1"
  "HEALTH_DELAY=0"
  "SUDO_BIN=$BIN/sudo"
  "SYSTEMCTL_BIN=$BIN/systemctl"
  "MOCK_APP_ROOT=$APP"
)

artifact="$TMP/boshi-server.jar"
printf 'good artifact\n' >"$artifact"
sha="$(sha256sum "$artifact" | awk '{print $1}')"
revision="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"

env "${common_env[@]}" "$DEPLOY" --jar "$artifact" --sha256 "$sha" --revision "$revision"
grep -Fq "BOSHI_RELEASE_SHA=$revision" "$APP/current/release.env"
successful_release="$(basename "$(readlink -f "$APP/current")")"

printf 'broken artifact\n' >"$artifact"
broken_sha="$(sha256sum "$artifact" | awk '{print $1}')"
broken_revision="bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
if env "${common_env[@]}" "MOCK_FAIL_REV=$broken_revision" \
  "$DEPLOY" --jar "$artifact" --sha256 "$broken_sha" --revision "$broken_revision"; then
  echo "Expected a failed readiness gate" >&2
  exit 1
fi
[[ "$(basename "$(readlink -f "$APP/current")")" == "$successful_release" ]]

rollback_release="20260701T000001Z_cccccccc"
mkdir "$APP/releases/$rollback_release"
printf 'rollback artifact\n' >"$APP/releases/$rollback_release/boshi-server.jar"
cat >"$APP/releases/$rollback_release/release.env" <<'ENV'
BOSHI_RELEASE_SHA=cccccccc
BOSHI_ARTIFACT_SHA256=rollback
ENV
env "${common_env[@]}" "$ROLLBACK" --release "$rollback_release"
[[ "$(basename "$(readlink -f "$APP/current")")" == "$rollback_release" ]]

legacy_release="20260707_192311"
mkdir "$APP/releases/$legacy_release"
printf 'legacy artifact\n' >"$APP/releases/$legacy_release/boshi-server.jar"
cat >"$APP/releases/$legacy_release/release.env" <<'ENV'
BOSHI_RELEASE_SHA=legacy
BOSHI_ARTIFACT_SHA256=legacy
ENV
env "${common_env[@]}" "$ROLLBACK" --release "$legacy_release"
[[ "$(basename "$(readlink -f "$APP/current")")" == "$legacy_release" ]]

# Return to a revision-aware release before exercising failed-target recovery.
env "${common_env[@]}" "$ROLLBACK" --release "$rollback_release"

if env "${common_env[@]}" "MOCK_FAIL_REV=$revision" "$ROLLBACK" --release "$successful_release"; then
  echo "Expected rollback target validation to fail" >&2
  exit 1
fi
[[ "$(basename "$(readlink -f "$APP/current")")" == "$rollback_release" ]]

mkdir "$APP/deploy.lock"
printf '%s\n' "$$" >"$APP/deploy.lock/pid"
set +e
env "${common_env[@]}" "$DEPLOY" --jar "$artifact" --sha256 "$broken_sha" --revision dddddddd
lock_rc=$?
set -e
[[ "$lock_rc" -eq 75 ]]

echo "DEPLOY_SCRIPT_TESTS_OK"
