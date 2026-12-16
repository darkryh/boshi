#!/bin/bash
# Run once on a dedicated Debian host. Does not start services or change existing roles.
set -Eeuo pipefail
[[ $EUID == 0 ]] || { echo "Run as root" >&2; exit 1; }
cd "$(dirname "$0")"
role=${1:?app or demo}
[[ "$role" == app || "$role" == demo ]]
if [[ -e /etc/boshi/role && $(cat /etc/boshi/role) != "$role" ]]; then
  echo "This host already has another Boshi role" >&2
  exit 1
fi
if [[ $role == demo ]] && systemctl is-active --quiet boshi.service; then
  echo "Refusing to colocate demo and application services" >&2
  exit 1
fi
for tool in curl pg_dump pg_restore python3 sha256sum flock; do command -v "$tool" >/dev/null; done
if ! id "boshi-$role" >/dev/null 2>&1; then
  useradd --system --user-group --no-create-home --shell /usr/sbin/nologin "boshi-$role"
fi
install -d -m 0700 /etc/boshi
printf '%s\n' "$role" > /etc/boshi/role
install -d -m 0755 "/opt/boshi-$role" "/opt/boshi-$role/releases"
install -m 0755 release.sh /usr/local/sbin/boshi-native-release
install -m 0755 backup.sh /usr/local/sbin/boshi-native-backup
install -m 0644 ./*.service ./*.timer /etc/systemd/system/
systemctl daemon-reload
if [[ -n ${2:-} ]]; then
  # Give this identity a single forced command and no writable home directory.
  public_key=$(cat "$2")
  [[ "$public_key" =~ ^ssh-ed25519\ [a-zA-Z0-9+/=]+(\ [a-zA-Z0-9._-]+)?$ ]]
  ssh-keygen -lf "$2" >/dev/null
  if ! id boshi-deploy >/dev/null 2>&1; then
    useradd --system --user-group --no-create-home --home-dir /var/lib/boshi-deploy --shell /bin/bash boshi-deploy
  fi
  [[ "$(getent passwd boshi-deploy | cut -d: -f6)" == /var/lib/boshi-deploy ]]
  install -d -m 0755 /var/lib/boshi-deploy /var/lib/boshi-deploy/.ssh
  install -m 0755 ssh-release.sh /usr/local/sbin/boshi-ssh-release
  auth=/var/lib/boshi-deploy/.ssh/authorized_keys
  line="restrict,command=\"/usr/local/sbin/boshi-ssh-release\" $public_key"
  if [[ -s "$auth" && "$(cat "$auth")" != "$line" ]]; then
    echo "A different deployment key is already installed" >&2
    exit 1
  fi
  printf '%s\n' "$line" > "$auth"
  chmod 0644 "$auth"
  policy=$(mktemp)
  trap 'rm -f "$policy"' EXIT
  printf 'boshi-deploy ALL=(root) NOPASSWD: /usr/local/sbin/boshi-native-release %s *\n' "$role" > "$policy"
  visudo -cf "$policy"
  install -m 0440 "$policy" /etc/sudoers.d/boshi-native-release
fi
