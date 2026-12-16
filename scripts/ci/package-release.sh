#!/usr/bin/env bash
set -euo pipefail
mkdir -p release
for module in app demo; do
  source_dir="artifacts/native-$module-$GITHUB_SHA"
  (cd "$source_dir" && sha256sum -c server.sha256)
  install -m 755 "$source_dir/server" "release/boshi-$module-linux-x64"
done
printf '%s\n' "$GITHUB_SHA" > release/REVISION
(cd release && sha256sum boshi-app-linux-x64 boshi-demo-linux-x64 REVISION > SHA256SUMS)
