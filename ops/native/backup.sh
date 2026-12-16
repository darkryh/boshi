#!/bin/bash
set -Eeuo pipefail
umask 077
module=${1:?}
[[ "$module" == app || "$module" == demo ]]
[[ "$(cat /etc/boshi/role)" == "$module" ]]
# A dedicated libpq service and root-only passfile keep credentials out of argv.
dir="/var/backups/boshi-$module"
install -d -m 0700 "$dir"
tmp=$(mktemp "$dir/.backup.XXXXXXXX")
trap 'rm -f -- "$tmp"' EXIT
pg_dump --dbname="service=boshi-$module" --no-owner --no-privileges -Fc -f "$tmp"
pg_restore --list "$tmp" >/dev/null
mv "$tmp" "$dir/$(date -u +%Y%m%dT%H%M%S)-$$.dump"
find "$dir" -maxdepth 1 -type f -name '*.dump' -mtime +14 -delete
