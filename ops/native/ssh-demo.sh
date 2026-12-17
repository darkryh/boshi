#!/bin/bash
# Forced SSH command for the demo key on a host shared with the application.
# Installed as /usr/local/sbin/boshi-demo-ssh. Never evaluate a client-supplied shell command.
set -eu
pattern='^sudo -n /usr/local/sbin/boshi-native-release demo ([0-9a-f]{40}) (rollback|[0-9a-f]{64})$'
site_pattern='^sudo -n /usr/local/sbin/boshi-site-release ([0-9a-f]{64})$'
if [[ ${SSH_ORIGINAL_COMMAND:-} =~ $site_pattern ]]; then
  exec /usr/bin/sudo -n /usr/local/sbin/boshi-site-release "${BASH_REMATCH[1]}"
fi
[[ ${SSH_ORIGINAL_COMMAND:-} =~ $pattern ]] || exit 2
exec /usr/bin/sudo -n /usr/local/sbin/boshi-demo-release demo "${BASH_REMATCH[1]}" "${BASH_REMATCH[2]}"
