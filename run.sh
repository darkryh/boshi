#!/bin/bash

# Build and run the boshi backend in the current terminal.
#
# Run this from a real terminal (Terminal.app, iTerm, the IntelliJ Terminal tab, or ssh): once the
# app is ready, the embedded Katalyst TUI inspector takes over the screen as the default developer
# view. Double Ctrl+C quits the inspector and stops the backend. Without a TTY (piped output, IDE
# Run window) the app falls back to normal logs and prints a one-time notice instead.
# Opt out of the TUI entirely with: KATALYST_TUI_ENABLED=false ./run.sh
#
# Profiles: all arguments are forwarded to the app, so profile selection works as usual:
#   ./run.sh --profile=dev          (or --profile=staging)
#   KATALYST_PROFILE=prod ./run.sh
#

SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
GRADLEW="$SCRIPT_DIR/gradlew"
BIN_FILE="$SCRIPT_DIR/boshi-server/boshi-app/build/install/boshi-app/bin/boshi-app"

cd "$SCRIPT_DIR" || exit 1
if [ -t 0 ] && [ -t 1 ]; then
    TUI_MODE=true
    GRADLE_ARGS="--quiet"
else
    TUI_MODE=false
    GRADLE_ARGS="--warning-mode all"
fi

"$GRADLEW" :boshi-server:boshi-app:installDist $GRADLE_ARGS || {
    echo "Build failed"
    exit 1
}

if [ ! -f "$BIN_FILE" ]; then
    echo "Error: Binary not found after build!"
    exit 1
fi

if [ "$TUI_MODE" = true ]; then
    # The embedded inspector owns this terminal. Suppress Logback output so it cannot corrupt the
    # full-screen UI; errors remain visible and the TUI exposes the boot/runtime state instead.
    export ROOT_LOG_LEVEL="${ROOT_LOG_LEVEL:-WARN}"
    export KATALYST_LOG_LEVEL="${KATALYST_LOG_LEVEL:-WARN}"
    export KATALYST_TELEMETRY_QUIET="${KATALYST_TELEMETRY_QUIET:-true}"
else
    echo "No interactive terminal detected: running with plain logs (no TUI)."
fi
exec "$BIN_FILE" "$@"
