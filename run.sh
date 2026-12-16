#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
module=${1:-preview}
if [[ $# -gt 0 ]]; then shift; fi
case "$module" in
  jvm-preview)
    ./gradlew --no-daemon :boshi-server:boshi-demo:installDist
    exec python3 scripts/ci/native-smoke.py --jvm-preview
    ;;
  preview) target=demo ;;
  app|demo) target=$module ;;
  *) echo "Usage: ./run.sh [jvm-preview|preview|app|demo]" >&2; exit 2 ;;
esac
if [[ -z ${GRAALVM_HOME:-} && -x .gradle/boshi-graalvm/Contents/Home/bin/native-image ]]; then
    export GRAALVM_HOME="$PWD/.gradle/boshi-graalvm/Contents/Home"
fi
: "${GRAALVM_HOME:?Use GraalVM 25 with Native Image}"
export JAVA_HOME="$GRAALVM_HOME"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew --no-daemon ":boshi-server:boshi-$target:nativeCompile"
if [[ $module == preview ]]; then
  exec python3 scripts/ci/native-smoke.py --preview
fi
exec "boshi-server/boshi-$target/build/native/nativeCompile/boshi-$target" "$@"
