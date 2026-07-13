#!/usr/bin/env bash
# Root-owned fixed-function helper invoked through narrowly-scoped sudo.
set -Eeuo pipefail
umask 0077

[[ "$(id -u)" -eq 0 ]] || { echo "boshi-db-backup must run as root" >&2; exit 1; }

ENV_FILE="${ENV_FILE:-/etc/default/boshi-env}"
BACKUP_DIR="${BACKUP_DIR:-/opt/boshi/backups}"
KEEP_BACKUPS="${KEEP_BACKUPS:-14}"
label="${1:-manual_$(date -u +%Y%m%dT%H%M%SZ)}"

[[ "$label" =~ ^[A-Za-z0-9._-]{1,80}$ ]] || { echo "Invalid backup label" >&2; exit 2; }
[[ -r "$ENV_FILE" ]] || { echo "Environment file is not readable: $ENV_FILE" >&2; exit 1; }

set -a
# The file is root-owned and is also consumed by systemd as trusted configuration.
# shellcheck source=/dev/null
source "$ENV_FILE"
set +a

: "${DB_URL:?DB_URL is required}"
: "${DB_USERNAME:?DB_USERNAME is required}"
: "${DB_PASSWORD:?DB_PASSWORD is required}"

case "$DB_URL" in
  jdbc:postgresql://*) postgres_url="${DB_URL#jdbc:}" ;;
  postgresql://*) postgres_url="$DB_URL" ;;
  *) echo "DB_URL must be PostgreSQL" >&2; exit 1 ;;
esac

install -d -m 0700 -o root -g root "$BACKUP_DIR"
destination="$BACKUP_DIR/${label}.dump"
[[ ! -e "$destination" ]] || { echo "Backup already exists: $destination" >&2; exit 1; }

PGUSER="$DB_USERNAME" PGPASSWORD="$DB_PASSWORD" pg_dump \
  --format=custom --compress=6 --no-owner --no-privileges \
  --file="$destination" --dbname="$postgres_url"
pg_restore --list "$destination" >/dev/null
chmod 0600 "$destination"

backups=()
while IFS= read -r backup; do
  [[ -n "$backup" ]] && backups+=("$backup")
done < <(ls -1t "$BACKUP_DIR"/*.dump 2>/dev/null || true)
for ((index=KEEP_BACKUPS; index<${#backups[@]}; index++)); do
  rm -f "${backups[$index]}"
done

echo "BACKUP_OK file=$destination bytes=$(stat -c %s "$destination")"
