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
#   ./run.sh --profile=dev          (or --katalyst-profile=staging)
#   KATALYST_PROFILE=prod ./run.sh
#
# The embedded TUI needs the local katalyst checkout next to this repo (see settings.gradle.kts);
# without it the build still works from Maven Central but runs with plain logs.

SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
GRADLEW="$SCRIPT_DIR/gradlew"
BIN_FILE="$SCRIPT_DIR/boshi-server/boshi-app/build/install/boshi-app/bin/boshi-app"

echo "Building boshi-app..."
cd "$SCRIPT_DIR" || exit 1
"$GRADLEW" :boshi-server:boshi-app:installDist --warning-mode all || {
    echo "Build failed"
    exit 1
}

if [ ! -f "$BIN_FILE" ]; then
    echo "Error: Binary not found after build!"
    exit 1
fi

if [ -t 0 ] && [ -t 1 ]; then
    echo "Launching boshi-app (bootstrap progress renders in the TUI, then the inspector)..."
else
    echo "No interactive terminal detected: running with plain logs (no TUI)."
fi
exec "$BIN_FILE" "$@"
