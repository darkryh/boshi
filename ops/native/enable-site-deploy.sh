#!/bin/bash
# Run once from your computer: ops/native/enable-site-deploy.sh user@demo-server
# Lets the existing deployment key publish the playground files, and nothing more.
set -Eeuo pipefail
cd "$(dirname "$0")"
if [[ ${1:-} != --install ]]; then
  target=${1:?Usage: enable-site-deploy.sh user@demo-server}
  # shellcheck disable=SC2029
  remote=$(COPYFILE_DISABLE=1 tar -cf - enable-site-deploy.sh site-release.sh ssh-release.sh ssh-demo.sh |
    ssh -T -o RemoteCommand=none "$target" 'set -e; dir=$(mktemp -d); tar -xf - -C "$dir"; echo "$dir"')
  [[ "$remote" =~ ^/[A-Za-z0-9._/-]+$ ]]
  # shellcheck disable=SC2029
  exec ssh -t -o RemoteCommand=none "$target" "sudo bash $remote/enable-site-deploy.sh --install; code=\$?; rm -rf $remote; exit \$code"
fi

[[ $EUID == 0 ]] || { echo "Run as root" >&2; exit 1; }
fail() { echo "$1 Nothing was changed." >&2; exit 1; }
if [[ -e /etc/boshi-demo/role ]]; then
  # Shared host: change only the demo's own identity, never the application's.
  role=/etc/boshi-demo/role user=boshi-demo-deploy wrapper=boshi-demo-ssh source=ssh-demo.sh
else
  role=/etc/boshi/role user=boshi-deploy wrapper=boshi-ssh-release source=ssh-release.sh
fi
[[ "$(cat "$role" 2>/dev/null)" == demo ]] || fail "This is not the Boshi demo server."
[[ -d /srv/boshi-demo ]] || fail "The website folder /srv/boshi-demo is missing."
id "$user" >/dev/null 2>&1 || fail "The $user user is missing. Set up the deployment key first."
[[ -f "/usr/local/sbin/$wrapper" ]] || fail "The deployment command $wrapper is missing. Set up the deployment key first."
policy=$(mktemp)
trap 'rm -f -- "$policy"' EXIT
echo "$user ALL=(root) NOPASSWD: /usr/local/sbin/boshi-site-release *" > "$policy"
visudo -cqf "$policy" || fail "The permission file is not valid."
install -m 0755 site-release.sh /usr/local/sbin/boshi-site-release
install -m 0755 "$source" "/usr/local/sbin/$wrapper"
install -m 0440 "$policy" /etc/sudoers.d/boshi-site-release
echo "Done. GitHub can now publish the demo website."
