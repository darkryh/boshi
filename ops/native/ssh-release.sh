#!/bin/bash
# Forced SSH command for the native release key. Never evaluate a client-supplied shell command.
set -euo pipefail
pattern='^sudo -n /usr/local/sbin/boshi-native-release (app|demo) ([0-9a-f]{40}) (rollback|[0-9a-f]{64})$'
site_pattern='^sudo -n /usr/local/sbin/boshi-site-release ([0-9a-f]{64})$'
if [[ ${SSH_ORIGINAL_COMMAND:-} =~ $site_pattern ]]; then
  exec /usr/bin/sudo -n /usr/local/sbin/boshi-site-release "${BASH_REMATCH[1]}"
fi
[[ ${SSH_ORIGINAL_COMMAND:-} =~ $pattern ]] || exit 2
exec /usr/bin/sudo -n /usr/local/sbin/boshi-native-release "${BASH_REMATCH[1]}" "${BASH_REMATCH[2]}" "${BASH_REMATCH[3]}"
