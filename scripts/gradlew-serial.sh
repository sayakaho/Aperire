#!/usr/bin/env sh
# Cross-process serial wrapper around ./gradlew so concurrent local agents
# share one warm Gradle/Kotlin daemon instead of spawning duplicate JVMs.
set -eu

SCRIPT_DIR="$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)"
REPO_ROOT="$(CDPATH='' cd -- "${SCRIPT_DIR}/.." && pwd)"
LOCK_DIR="${TMPDIR:-/tmp}/aperire-gradle.lock"
PID_FILE="${LOCK_DIR}/pid"
WAIT_NOTIFIED=0

cleanup() {
  if [ -f "$PID_FILE" ] && [ "$(cat "$PID_FILE" 2>/dev/null || true)" = "$$" ]; then
    rm -rf "$LOCK_DIR" 2>/dev/null || true
  fi
}

while ! mkdir "$LOCK_DIR" 2>/dev/null; do
  if [ -f "$PID_FILE" ]; then
    OWNER_PID="$(cat "$PID_FILE" 2>/dev/null || true)"
    if [ -n "$OWNER_PID" ] && ! kill -0 "$OWNER_PID" 2>/dev/null; then
      rm -rf "$LOCK_DIR" 2>/dev/null || true
      continue
    fi
  fi
  if [ "$WAIT_NOTIFIED" -eq 0 ]; then
    printf '%s\n' "[gradlew-serial] Another Gradle command is running; waiting to reuse the warm daemon..." >&2
    WAIT_NOTIFIED=1
  fi
  sleep 1
done

printf '%s\n' "$$" > "$PID_FILE"
trap cleanup EXIT INT TERM HUP

cd "$REPO_ROOT"
./gradlew "$@"
