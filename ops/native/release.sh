#!/bin/bash
# Install root-owned as /usr/local/sbin/boshi-native-release. The SSH user may only
# call the configured module. It must have no write access to releases or hooks.
set -Eeuo pipefail
umask 077
module=${1:?}
case "$module" in
  demo) url=http://127.0.0.1:8091/ready ;;
  app) url=http://127.0.0.1:8090/ready/production ;;
  *) exit 2 ;;
esac
[[ "$(cat /etc/boshi/role)" == "$module" ]]
root="/opt/boshi-$module"
unit="boshi@$module.service"
cd "$root"
exec 9>release.lock
flock -n 9
revision=${2:?}
[[ "$revision" =~ ^[0-9a-f]{40}$ ]]
old=$(readlink current || true)
candidate="releases/$revision"
if systemctl is-active --quiet boshi.service; then
  echo "Stop the legacy worker before native cutover" >&2
  exit 1
fi
stage=$(mktemp -d "$root/.stage-XXXXXXXX")
headers=$(mktemp)
trap 'rm -f -- "$headers"; rm -rf -- "$stage"' EXIT
if [[ ${3:-} == rollback ]]; then
  [[ -f "$candidate/server" ]]
  (cd "$candidate" && sha256sum -c server.sha256)
else
  digest=${3:?}
  [[ "$digest" =~ ^[0-9a-f]{64}$ && ! -e "$candidate" ]]
  head -c 268435457 > "$stage/server"
  [[ $(stat -c%s "$stage/server") -le 268435456 ]]
  printf '%s  server\n' "$digest" > "$stage/server.sha256"
  (cd "$stage" && sha256sum -c server.sha256)
  printf 'BOSHI_RELEASE_SHA=%s\nBOSHI_ARTIFACT_SHA256=%s\nBOSHI_MAIL_MODE=live\n' "$revision" "$digest" > "$stage/release.env"
  chmod 755 "$stage" "$stage/server"
fi
# Backups are host-local. Refuse the switch if the dump or verification fails.
/usr/local/sbin/boshi-native-backup "$module"
if [[ ${3:-} != rollback ]]; then mv -T "$stage" "$candidate"; fi
switch() {
  ln -s "$1" ".next-$$" || return 1
  mv -Tf ".next-$$" current || return 1
  systemctl restart "$unit"
}
healthy() {
  local result

  for _ in {1..45}; do
    if systemctl is-active --quiet "$unit" && result=$(curl --noproxy '*' -D "$headers" --max-time 2 -fsS "$url"); then
      if [[ "$module" == demo && "$result" == READY ]] &&
          tr -d '\r' < "$headers" | grep -Fxiq "X-Boshi-Revision: $revision"; then return 0; fi
      if [[ "$module" == app ]] && python3 -c 'import json,sys; j=json.load(sys.stdin);sys.exit(j.get("status")!="READY" or j.get("revision")!=sys.argv[1] or j.get("artifactSha256")!=sys.argv[2])' "$revision" "$(cut -d' ' -f1 current/server.sha256)" <<<"$result"; then return 0; fi
    fi
    sleep 1
  done
  return 1
}
if switch "$candidate" && healthy; then
  echo "Ready $module $revision"
else
  if [[ -n "$old" ]]; then
    revision=${old##*/}
    switch "$old"
    healthy || echo "Rollback unhealthy" >&2
  else
    systemctl stop "$unit"
    unlink current
  fi
  exit 1
fi
