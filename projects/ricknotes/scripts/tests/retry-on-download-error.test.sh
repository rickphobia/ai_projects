#!/usr/bin/env bash
# Tests scripts/retry-on-download-error.sh with a fake command that replays a saved Gradle log.
# Run: scripts/tests/retry-on-download-error.test.sh
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
script="$here/../retry-on-download-error.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

# fake <exit code> <log>...: each run replays the next log and fails with the exit code; once the
# logs are used up, it succeeds. Each run appends "run" to $EVENTS.
cat >"$work/fake" <<'FAKE'
#!/usr/bin/env bash
echo run >>"$EVENTS"
code=$1
shift "$(grep -c '^run$' "$EVENTS")"
if [[ $# -gt 0 ]]; then cat "$1"; exit "$code"; fi
echo "BUILD SUCCESSFUL"
FAKE
# A sleep that returns at once and appends "wait <seconds>" to $EVENTS.
mkdir "$work/bin"
cat >"$work/bin/sleep" <<'FAKE'
#!/usr/bin/env bash
echo "wait $1" >>"$EVENTS"
FAKE
chmod +x "$work/fake" "$work/bin/sleep"
export EVENTS="$work/events" PATH="$work/bin:$PATH"
unset RETRY_WAITS

check() { # check <description> <expected exit> <expected events> <command> [args...]
  local description=$1 want_status=$2 want_events=$3 status=0 events
  shift 3
  : >"$EVENTS"
  "$script" "$@" >/dev/null 2>&1 || status=$?
  events=$(paste -sd, "$EVENTS")
  if [[ $status -eq $want_status && $events == "$want_events" ]]; then
    printf 'ok   %s\n' "$description"
  else
    printf 'FAIL %s: exit %s (want %s), events %s (want %s)\n' \
      "$description" "$status" "$want_status" "$events" "$want_events"
    failures=$((failures + 1))
  fi
}

download="$here/logs/download-error.log"
test_failure="$here/logs/test-failure.log"

check "success: runs once" 0 "run" "$work/fake" 1
check "download error: waits, then succeeds" 0 "run,wait 60,run" "$work/fake" 1 "$download"
check "two download errors: waits longer the second time" 0 "run,wait 60,run,wait 180,run" \
  "$work/fake" 1 "$download" "$download"
check "download error every time: gives up with its own exit code" 7 "run,wait 60,run,wait 180,run" \
  "$work/fake" 7 "$download" "$download" "$download" "$download"
check "test failure: no wait, no retry, its own exit code" 7 "run" "$work/fake" 7 "$test_failure"
for log in sdk-tools sdk-tools-429 sdk-packages gradle gradle-503 gradle-429 dependency-503 dependency-429; do
  check "$log download error: waits, then succeeds" 0 "run,wait 60,run" \
    "$work/fake" 1 "$here/logs/$log-download-error.log"
done
for log in sdk-checksum sdk-tools-403 sdk-tools-404 gradle-403 dependency-403 dependency-404 lint compile; do
  check "$log failure: no retry" 7 "run" "$work/fake" 7 "$here/logs/$log-failure.log"
done
check "download error, then a test failure: stops there" 7 "run,wait 60,run" \
  "$work/fake" 7 "$download" "$test_failure"
RETRY_WAITS="0" check "RETRY_WAITS sets the waits and the number of retries" 7 "run,wait 0,run" \
  "$work/fake" 7 "$download" "$download" "$download"
RETRY_WAITS="soon" check "a bad RETRY_WAITS stops before the command runs" 2 "" "$work/fake" 1

exit $((failures > 0))
