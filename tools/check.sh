#!/usr/bin/env bash
# The checks an agent has to pass before its work is merged: tests, build, models.
#
#   tools/check.sh          everything
#   tools/check.sh quick    tests and build only (the models take about two minutes)
#
# Needs ANDROID_HOME. The models need a Python with numpy and pillow: PYTHON=/path/to/python
# It cannot say whether the game looks right. For that, run it in the emulator and look.
set -euo pipefail
cd "$(dirname "$0")/.."

# How much of a drawn shadow may lie elsewhere than the shadow the rules count, on average, in percent.
SHADOW_LIMIT=${SHADOW_LIMIT:-12}
PYTHON=${PYTHON:-python3}
: "${ANDROID_HOME:?set ANDROID_HOME to an Android SDK with platform 35}"

# Agents in other worktrees share this machine: one build at a time, where flock exists.
gradle() {
    if command -v flock > /dev/null; then flock /tmp/gradle.lock ./gradlew "$@"; else ./gradlew "$@"; fi
}

echo "1. Tests: the sun, the rules, every garden solved by the solver, the game"
gradle :core:test :app:testDebugUnitTest -q --console=plain

echo "2. Build"
gradle :app:assembleDebug -q --console=plain
ls -l app/build/outputs/apk/debug/app-debug.apk

if [ "${1:-}" = quick ]; then
    echo "Passed. The models were not checked."
    exit 0
fi

echo "3. Models: size, flicker, and the drawn shadow against the counted one"
report=$(mktemp)
trap 'rm -f "$report"' EXIT
"$PYTHON" models/check.py > "$report"
cat "$report"

# check.py only reports. This is where a report becomes a no.
awk -v limit="$SHADOW_LIMIT" '
    /FLICKER/ { print "warning: " $1 " has faces that may flicker" }
    match($0, /shadow wrong by [0-9]+/) {
        seen++
        wrong = substr($0, RSTART + 16, RLENGTH - 16) + 0
        if (wrong > limit) { print "FAILED: the shadow of " $1 " is wrong by " wrong " %, more than " limit " %"; bad = 1 }
    }
    END {
        if (!seen) { print "FAILED: no shadow was compared"; bad = 1 }
        exit bad
    }' "$report"

echo "Passed. Now look at it in the emulator."
