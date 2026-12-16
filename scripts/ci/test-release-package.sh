#!/usr/bin/env bash
set -euo pipefail
helper="$PWD/scripts/ci/package-release.sh"
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
cd "$tmp"
export GITHUB_SHA=0123456789012345678901234567890123456789
for module in app demo; do
  artifact="artifacts/native-$module-$GITHUB_SHA"
  mkdir -p "$artifact"
  echo "$module" > "$artifact/server"
  (cd "$artifact" && sha256sum server > server.sha256)
done
"$helper"
(cd release && sha256sum -c SHA256SUMS)
[[ $(cat release/REVISION) == "$GITHUB_SHA" ]]
[[ $(cat release/boshi-app-linux-x64) == app ]]
[[ $(cat release/boshi-demo-linux-x64) == demo ]]
echo mismatch > "artifacts/native-demo-$GITHUB_SHA/server"
if "$helper" >/dev/null 2>&1; then exit 1; fi
for cmd in 'id' 'sudo -n /usr/local/sbin/boshi-native-release app illegal rollback' \
  "sudo -n /usr/local/sbin/boshi-native-release app $GITHUB_SHA rollback; id"; do
  if SSH_ORIGINAL_COMMAND="$cmd" "$OLDPWD/ops/native/ssh-release.sh"; then exit 1; fi
done
echo RELEASE_PACKAGE_OK
