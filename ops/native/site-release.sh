#!/bin/bash
# Install root-owned as /usr/local/sbin/boshi-site-release. Reads a tar of the public
# playground files on stdin. Only the names below are ever written, as plain files.
set -Eeuo pipefail
umask 022
digest=${1:?}
[[ "$digest" =~ ^[0-9a-f]{64}$ ]]
# A demo that shares its host with the application keeps its role separately.
role=/etc/boshi/role
if [[ -e /etc/boshi-demo/role ]]; then role=/etc/boshi-demo/role; fi
[[ "$(cat "$role")" == demo ]]
site=/srv/boshi-demo
[[ -d "$site" ]]
# Pages go last so they never refer to assets that are not in place yet.
files=(favicon.svg site.css site.js privacy.html index.html)
exec 9>/run/boshi-site-release.lock
flock -n 9
stage=$(mktemp -d)
trap 'rm -rf -- "$stage"' EXIT
head -c 1048577 > "$stage/site.tar"
[[ $(stat -c%s "$stage/site.tar") -le 1048576 ]]
printf '%s  %s\n' "$digest" "$stage/site.tar" | sha256sum -c --quiet -
mkdir "$stage/new" "$stage/old"
for name in "${files[@]}"; do
  # Extract contents to stdout. Links, modes and paths in the archive are never applied.
  tar -xOf "$stage/site.tar" "$name" > "$stage/new/$name"
  [[ -s "$stage/new/$name" ]]
  if [[ -f "$site/$name" ]]; then cp -- "$site/$name" "$stage/old/$name"; fi
done
# A page without its public captcha key could not send anything.
if grep -q 'content="local"' "$stage/new/index.html" || grep -q 'abuse@example.org' "$stage/new/privacy.html"; then
  echo "Refusing unrendered site files" >&2
  exit 1
fi
place() {
  install -m 0644 "$1/$2" "$site/.$2.next" && mv -fT "$site/.$2.next" "$site/$2"
}
for name in "${files[@]}"; do
  if ! place "$stage/new" "$name"; then
    echo "Restoring the previous site" >&2
    for old in "$stage"/old/*; do place "$stage/old" "${old##*/}" || true; done
    exit 1
  fi
done
echo "Published site $digest"
